package cn.focuslink.camera;
import java.io.*;
import java.net.*;
import java.nio.*;
import java.util.*;
import javax.net.SocketFactory;

final class Ptp implements Closeable {
    Socket command,events;
    InputStream in;
    int tx;
    static ByteBuffer buf(int n){return ByteBuffer.allocate(n).order(ByteOrder.LITTLE_ENDIAN);}
    static byte[] read(InputStream in,int n)throws IOException{
        byte[] b=new byte[n];new DataInputStream(in).readFully(b);return b;
    }
    static ByteBuffer packet(InputStream in)throws IOException{
        int n=ByteBuffer.wrap(read(in,4)).order(ByteOrder.LITTLE_ENDIAN).getInt();
        if(n<8||n>67108864)throw new IOException("PTP 长度异常");
        return ByteBuffer.wrap(read(in,n-4)).order(ByteOrder.LITTLE_ENDIAN);
    }
    static void send(Socket s,int type,ByteBuffer body)throws IOException{
        int n=body.position();
        s.getOutputStream().write(buf(n+8).putInt(n+8).putInt(type).put(body.array(),0,n).array());
    }
    static Socket connect(SocketFactory f,String host)throws IOException{
        Socket s=f.createSocket();
        try{s.connect(new InetSocketAddress(host,15740),4500);s.setSoTimeout(20000);return s;}
        catch(IOException e){s.close();throw e;}
    }
    void open(SocketFactory f,String host,UUID id)throws IOException{
        command=connect(f,host);in=command.getInputStream();
        send(command,1,buf(64).putLong(id.getMostSignificantBits()).putLong(id.getLeastSignificantBits())
             .put("FocusLink\0".getBytes("UTF-16LE")).putInt(65536));
        ByteBuffer ack=packet(in);
        if(ack.getInt()!=2)throw new IOException("相机拒绝传输连接");
        events=connect(f,host);
        send(events,3,buf(4).putInt(ack.getInt()));
        if(packet(events.getInputStream()).getInt()!=4)throw new IOException("事件通道失败");
        events.setSoTimeout(0);
        new Thread(()->{try{while(!events.isClosed())if(packet(events.getInputStream()).getInt()==13)send(events,14,buf(0));}catch(IOException ignored){}}).start();
        call(0x1002,null,1);
    }
    ByteBuffer call(int op,OutputStream target,int... args)throws IOException{
        int id=tx++;
        ByteBuffer req=buf(10+4*args.length).putInt(op==0x1002?1:3).putShort((short)op).putInt(id);
        for(int a:args)req.putInt(a);
        send(command,6,req);
        ByteArrayOutputStream mem=new ByteArrayOutputStream();
        long expected=-1,total=0;
        while(true){
            ByteBuffer p=packet(in);int type=p.getInt();
            if(type==13){send(command,14,buf(0));continue;}
            if(type==7){
                int code=p.getShort()&65535;
                if(p.getInt()!=id||code!=0x2001)throw new IOException("PTP "+Integer.toHexString(code));
                if(expected>=0&&expected!=0xffffffffL&&expected!=total)throw new IOException("传输不完整");
                return ByteBuffer.wrap(mem.toByteArray()).order(ByteOrder.LITTLE_ENDIAN);
            }
            if(p.getInt()!=id)throw new IOException("PTP 序号错误");
            if(type==9)expected=p.getLong();
            else if(type==10||type==12){
                total+=p.remaining();
                if(target==null&&total>8388608)throw new IOException("元数据过大");
                (target==null?mem:target).write(p.array(),p.position(),p.remaining());
            }else throw new IOException("PTP 帧异常");
        }
    }
    static int[] ints(ByteBuffer b)throws IOException{
        int n=b.getInt();if(n<0||n>b.remaining()/4)throw new IOException("列表错误");
        int[] a=new int[n];b.asIntBuffer().get(a);return a;
    }
    List<Integer> list()throws IOException{
        List<Integer> out=new ArrayList<>();
        for(int store:ints(call(0x1004,null)))
            for(int h:ints(call(0x1007,null,store,0,0)))out.add(h);
        Collections.reverse(out);return out;
    }
    String name(int h)throws IOException{
        ByteBuffer b=call(0x1008,null,h);
        b.position(52);int n=b.get()&255;
        if(n<2)return "";
        byte[] raw=new byte[(n-1)*2];b.get(raw);
        return new String(raw,"UTF-16LE").replaceAll("[^A-Za-z0-9._-]","_");
    }
    public void close(){
        for(Socket s:new Socket[]{command,events})if(s!=null)try{s.close();}catch(IOException ignored){}
    }
}
