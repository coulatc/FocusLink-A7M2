package cn.focuslink.camera;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;

final class SonyTag {
    final String name,pass;
    private SonyTag(String n,String p){name=n;pass=p;}
    static SonyTag parse(byte[] bytes){
        if(bytes==null||bytes.length>4096)return null;
        ByteBuffer b=ByteBuffer.wrap(bytes);
        String name=null,pass=null;
        boolean version=false;
        while(b.hasRemaining()){
            if(b.remaining()<4)return null;
            int field=b.getShort()&65535;
            int length=10*(b.get()&255)+(b.get()&255);
            if(length>b.remaining())return null;
            byte[] value=new byte[length];b.get(value);
            switch(field){
                case 1:
                    if(length!=1||value[0]!=16)return null;
                    version=true;break;
                case 0x1000:
                    if(name!=null||length>32)return null;
                    name=new String(value,StandardCharsets.UTF_8);break;
                case 0x1001:
                    if(pass!=null)return null;
                    pass=new String(value,StandardCharsets.US_ASCII);break;
                case 0x1004:
                    if(length>1||length==1&&value[0]!=0&&value[0]!=1)return null;
            }
        }
        if(!version||name==null||!name.matches("DIRECT-[A-Za-z0-9_-]+:ILCE-7M2")||
            pass==null||!pass.matches("[ -~]{8,63}"))return null;
        return new SonyTag(name,pass);
    }
}
