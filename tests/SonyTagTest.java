package cn.focuslink.camera;
import java.io.*;
import java.util.Arrays;
public class SonyTagTest {
 public static void main(String[] args)throws Exception{
  ByteArrayOutputStream data=new ByteArrayOutputStream();
  DataOutputStream out=new DataOutputStream(data);
  out.writeShort(1);out.writeShort(1);out.writeByte(16);
  out.writeShort(0x1000);out.writeUTF("DIRECT-ab12:ILCE-7M2");
  out.writeShort(0x1001);out.writeUTF("testOnly");
  byte[] valid=data.toByteArray();
  SonyTag t=SonyTag.parse(valid);
  if(t==null||!"testOnly".equals(t.pass)||!"DIRECT-ab12:ILCE-7M2".equals(t.name))throw new AssertionError();
  for(int n=0;n<valid.length;n++)if(SonyTag.parse(Arrays.copyOf(valid,n))!=null)throw new AssertionError();
  out.writeShort(0x1004);out.writeShort(1);out.writeByte(2);
  if(SonyTag.parse(data.toByteArray())!=null)throw new AssertionError();
  System.out.println("PASS: NFC credentials, invalid lengths and disabled Wi-Fi");
 }
}
