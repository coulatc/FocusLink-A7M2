package cn.focuslink.camera;
import java.io.*;
import java.net.*;
import java.nio.*;
import java.util.*;
import javax.net.SocketFactory;

public class ProtocolTest {
    static class Mock extends Socket {
        ByteArrayOutputStream replies=new ByteArrayOutputStream();
        public OutputStream getOutputStream(){return replies;}
    }
    static void check(boolean ok){if(!ok)throw new AssertionError();}
    public static void main(String[] args)throws Exception{
        byte[] h=new byte[141];
        h[0]=-1;h[1]=1;h[8]=36;h[9]=53;h[10]=104;h[11]=121;
        h[14]=4;h[15]=1;h[136]=-1;h[137]=-40;h[138]=-1;h[139]=-39;
        check(Arrays.equals(Live.frame(new ByteArrayInputStream(h)),new byte[]{-1,-40,-1,-39}));
        try{Live.frame(new ByteArrayInputStream(Arrays.copyOf(h,138)));throw new AssertionError();}catch(EOFException ok){}
        Mock server=new Mock(),client=new Mock();
        Ptp.send(server,9,Ptp.buf(12).putInt(0).putLong(8));
        Ptp.send(server,10,Ptp.buf(8).putInt(0).putInt(1));
        Ptp.send(server,12,Ptp.buf(8).putInt(0).putInt(2026));
        Ptp.send(server,7,Ptp.buf(6).putShort((short)0x2001).putInt(0));
        Ptp p=new Ptp();p.command=client;p.in=new ByteArrayInputStream(server.replies.toByteArray());
        check(Ptp.ints(p.call(0x1007,null,-1,0,0))[0]==2026);
        ByteBuffer request=Ptp.packet(new ByteArrayInputStream(client.replies.toByteArray()));
        check(request.getInt()==6&&request.getInt()==3&&request.getShort()==0x1007);
        System.out.println("Live frame, truncation and simulated PTP/IP exchange passed");
    }
}
