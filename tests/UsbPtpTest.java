package cn.focuslink.camera;
import java.io.*;
import java.nio.*;
import java.util.*;

public class UsbPtpTest {
    static void check(boolean ok){if(!ok)throw new AssertionError();}
    public static void main(String[] args)throws Exception{
        byte[] image=new byte[68012];
        for(int i=0;i<image.length;i++)image[i]=(byte)i;
        byte[] wire=new byte[24+image.length];
        UsbPtp.le(wire).putInt(image.length+12).putShort((short)2).putShort((short)0x1009).putInt(1).put(image)
            .putInt(12).putShort((short)3).putShort((short)0x2001).putInt(1);
        for(int block:new int[]{7,512,16384}){
            UsbPtp p=new UsbPtp(new UsbPtp.Pipe(){
                int pos;
                public int write(byte[] packet){
                    check(UsbPtp.le(packet).getInt(12)==0xffffc001);return packet.length;
                }
                public int read(byte[] dst,int n){
                    int count=Math.min(block,wire.length-pos);
                    System.arraycopy(wire,pos,dst,0,count);pos+=count;return count;
                }
            });
            check(Arrays.equals(image,p.get(0x1009,0xffffc001)));
        }
        ByteBuffer props=UsbPtp.le(new byte[32]);
        props.putLong(2).putShort((short)0xd218).putShort((short)2).putShort((short)0).put((byte)0).put((byte)72).put((byte)2).putShort((short)0);
        props.putShort((short)0xd215).putShort((short)4).putShort((short)0).putShort((short)0).putShort((short)0x8001).put((byte)0);
        Map<Integer,Integer> read=UsbPtp.properties(Arrays.copyOf(props.array(),props.position()));
        check(read.get(0xd218)==72&&read.get(0xd215)==0x8001);
        ByteBuffer wb=UsbPtp.le(new byte[25]);
        wb.putLong(1).putShort((short)0x5005).putShort((short)4).putShort((short)257)
            .putShort((short)2).putShort((short)4).put((byte)2).putShort((short)2).putShort((short)2).putShort((short)4);
        Map<Integer,Integer> flags=new HashMap<>();
        Map<Integer,List<Integer>> enums=new HashMap<>();
        check(UsbPtp.properties(wb.array(),flags,enums).get(0x5005)==4);
        check(flags.get(0x5005)==257&&enums.get(0x5005).equals(Arrays.asList(2,4)));
        check(UsbPtp.isoStops(Arrays.asList(51200,0xffffff,50,25600,32000,40000,51200,
            100,100,0x1000064,0x1ffffff,0,123)).equals(Arrays.asList(0xffffff,50,100,25600)));
        check(UsbPtp.focusPoint(0)==0);
        check(UsbPtp.focusPoint(500*1001+500)==((320<<16)|240));
        check(UsbPtp.focusPoint(1002000)==((639<<16)|479));
        check(UsbPtp.jpeg(new byte[]{0,0,-1,-40,-1,4,-1,-39,0}).length==6);
        System.out.println("USB PTP packet fragmentation, property lists, capture flags and JPEG passed");
    }
}
