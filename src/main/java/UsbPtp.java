package cn.focuslink.camera;

import java.io.*;
import java.nio.*;
import java.util.*;

// PTP over USB (not PTP/IP). Only one transaction is outstanding at a time.
final class UsbPtp {
    interface Pipe {
        int read(byte[] target,int length);
        int write(byte[] data);
    }
    final Pipe pipe;
    final byte[] block=new byte[16384];
    int pos,end,sequence;
    UsbPtp(Pipe p){pipe=p;}
    static ByteBuffer le(byte[] b){return ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN);}
    static byte[] word(int value){return new byte[]{(byte)value,(byte)(value>>>8)};}
    // The 7M2 description includes other bodies' extended and multi-frame modes.
    static List<Integer> isoStops(List<Integer> reported){
        int[] still={0xffffff,50,64,80,100,125,160,200,250,320,400,500,640,800,1000,
            1250,1600,2000,2500,3200,4000,5000,6400,8000,10000,12800,16000,20000,25600};
        List<Integer> valid=new ArrayList<>();
        for(int value:still)if(reported.contains(value))valid.add(value);
        return valid;
    }
    static int focusPoint(int point){
        if(point<0||point>1002000)throw new IllegalArgumentException("对焦点超出画面");
        int x=(point/1001*639+500)/1000,y=(point%1001*479+500)/1000;
        return (x<<16)|y;
    }
    static final class Response extends IOException{
        final int code;
        Response(int op,int rc){super(String.format("USB %04X → %04X",op,rc));code=rc;}
    }
    void send(int type,int op,int id,byte[] data)throws IOException{
        byte[] packet=new byte[12+data.length];
        le(packet).putInt(packet.length).putShort((short)type).putShort((short)op).putInt(id).put(data);
        if(pipe.write(packet)!=packet.length)throw new IOException("USB 写入失败");
    }
    void read(OutputStream out,int size)throws IOException{
        int zeros=0;
        while(size>0){
            if(pos==end){
                pos=0;end=pipe.read(block,block.length);
                if(end<0||end==0&&++zeros>3){end=0;throw new IOException("USB 读取超时");}
                if(end==0)continue;
            }
            int n=Math.min(size,end-pos);
            out.write(block,pos,n);pos+=n;size-=n;
        }
    }
    byte[] get(int op,int... params)throws IOException{
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        transact(op,null,out,4194304,params);return out.toByteArray();
    }
    void put(int op,int prop,byte[] bytes)throws IOException{
        transact(op,bytes,new ByteArrayOutputStream(),1024,prop);
    }
    void transact(int op,byte[] payload,OutputStream out,int limit,int... params)throws IOException{
        int id=op==0x1002?0:++sequence;
        ByteBuffer args=le(new byte[params.length*4]);
        for(int p:params)args.putInt(p);
        send(1,op,id,args.array());
        if(payload!=null)send(2,op,id,payload);
        for(int i=0;i<10;i++){
            ByteArrayOutputStream header=new ByteArrayOutputStream(12);
            read(header,12);ByteBuffer b=le(header.toByteArray());
            int n=b.getInt()-12,type=b.getShort()&65535,code=b.getShort()&65535,tx=b.getInt();
            if(n<0||n>134217728)throw new IOException("USB 数据长度错误");
            if(tx!=id){read(new OutputStream(){public void write(int n){} public void write(byte[] b,int off,int len){}},n);continue;}
            if(type==3){
                if(n>32)throw new IOException("USB 响应异常");
                read(new ByteArrayOutputStream(),n);
                if(code!=0x2001)throw new Response(op,code);
                return;
            }
            if(type!=2||code!=op||n>limit)throw new IOException("USB 数据包异常");
            read(out,n);limit-=n;
        }
        throw new IOException("USB 事务失步");
    }
    static int value(ByteBuffer b,int type)throws IOException{
        if(type==65535){int chars=b.get()&255;b.position(b.position()+2*chars);return 0;}
        if((type&0x4000)!=0){
            int count=b.getInt();
            if(count<0||count>65536)throw new IOException("属性数组异常");
            for(int i=0;i<count;i++)value(b,type&0x3fff);
            return 0;
        }
        switch(type){
            case 1:return b.get();case 2:return b.get()&255;
            case 3:return b.getShort();case 4:return b.getShort()&65535;
            case 5:case 6:return b.getInt();
            case 7:case 8:return (int)b.getLong();
            case 9:case 10:b.position(b.position()+16);return 0;
            default:throw new IOException("未知属性类型 "+type);
        }
    }
    static Map<Integer,Integer> properties(byte[] bytes)throws IOException{
        return properties(bytes,null,null);
    }
    static Map<Integer,Integer> properties(byte[] bytes,Map<Integer,Integer> flagsByCode,Map<Integer,List<Integer>> options)throws IOException{
        ByteBuffer b=le(bytes);Map<Integer,Integer> values=new HashMap<>();
        try{
            long count=b.getLong();
            if(count<0||count>2048)throw new IOException("属性数量错误");
            for(int i=0;i<count;i++){
                int code=b.getShort()&65535,t=b.getShort()&65535;
                int flags=b.getShort()&65535;value(b,t);int v=value(b,t);values.put(code,v);
                if(flagsByCode!=null)flagsByCode.put(code,flags);
                int form=b.get()&255;
                if(form==1){for(int j=0;j<3;j++)value(b,t);}
                else if(form==2){
                    List<Integer> list=new ArrayList<>();
                    for(int j=b.getShort()&65535;j>0;j--)list.add(value(b,t));
                    if(options!=null)options.put(code,list);
                    if(b.remaining()>=2&&(b.getShort(b.position())&65535)<512)
                        for(int j=b.getShort()&65535;j>0;j--)value(b,t);
                }else if(form!=0)throw new IOException("属性格式异常 "+form);
            }
        }catch(RuntimeException e){throw new IOException("属性记录不完整 "+values.size(),e);}
        return values;
    }
    static byte[] jpeg(byte[] bytes)throws IOException{
        int a=0,b=bytes.length;
        while(a+2<b&&!(bytes[a]==-1&&bytes[a+1]==-40&&bytes[a+2]==-1))a++;
        while(b>a+2&&!(bytes[b-2]==-1&&bytes[b-1]==-39))b--;
        if(b<=a+2)throw new IOException("取景帧无效");
        return Arrays.copyOfRange(bytes,a,b);
    }
}
