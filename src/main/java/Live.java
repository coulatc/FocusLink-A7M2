package cn.focuslink.camera;
import java.io.*;
class Live {
    static byte[] frame(InputStream in)throws IOException{
        byte[] h=Ptp.read(in,136);
        if((h[0]&255)!=255||h[8]!=36||h[9]!=53||h[10]!=104||h[11]!=121)throw new IOException("帧头错误");
        int n=((h[12]&255)<<16)|((h[13]&255)<<8)|(h[14]&255);
        if(n>4194304)throw new IOException("帧过大");
        byte[] data=Ptp.read(in,n);Ptp.read(in,h[15]&255);
        return h[1]==1?data:null;
    }
}
