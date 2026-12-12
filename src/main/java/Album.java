package cn.focuslink.camera;
import java.io.*;
import java.net.*;
import java.util.*;
import org.w3c.dom.*;
import javax.xml.parsers.*;
import org.xml.sax.InputSource;

final class Album {
    interface Connection {HttpURLConnection open(String url)throws Exception;}
    final Connection factory;
    final String endpoint;
    final List<Photo> photos=new ArrayList<>();
    static class Photo {String title,thumb="",url="",large="",date="";int score;}
    Album(Connection f,String host){
        factory=f;endpoint="http://"+host+":64321/upnp/control/ContentDirectory";
    }
    static Document parse(String text)throws Exception{
        if(text.contains("<!DOCTYPE"))throw new IOException("无效目录");
        DocumentBuilderFactory f=DocumentBuilderFactory.newInstance();
        f.setExpandEntityReferences(false);f.setNamespaceAware(true);
        return f.newDocumentBuilder().parse(new InputSource(new StringReader(text)));
    }
    static String field(Element e,String tag){
        Node n=e.getElementsByTagNameNS("*",tag).item(0);
        return n==null?"":n.getTextContent();
    }
    static byte[] read(HttpURLConnection c,int max)throws IOException{
        try(InputStream in=c.getInputStream()){
            ByteArrayOutputStream out=new ByteArrayOutputStream();
            byte[] buf=new byte[16384];int n;
            while((n=in.read(buf))!=-1){if((max-=n)<0)throw new IOException("目录过大");out.write(buf,0,n);}
            return out.toByteArray();
        }finally{c.disconnect();}
    }
    void browse(String id,int depth)throws Exception{
        if(depth>6||!id.matches("[A-Za-z0-9_.-]+"))throw new IOException("目录格式错误");
        int offset=0,total;
        do{
            String service="urn:schemas-upnp-org:service:ContentDirectory:1";
            String xml="<s:Envelope xmlns:s='http://schemas.xmlsoap.org/soap/envelope/' s:encodingStyle='http://schemas.xmlsoap.org/soap/encoding/'><s:Body><u:Browse xmlns:u='"+service+"'><ObjectID>"+id+"</ObjectID><BrowseFlag>BrowseDirectChildren</BrowseFlag><Filter>*</Filter><StartingIndex>"+offset+"</StartingIndex><RequestedCount>48</RequestedCount><SortCriteria/></u:Browse></s:Body></s:Envelope>";
            HttpURLConnection c=factory.open(endpoint);
            c.setDoOutput(true);c.setRequestProperty("Content-Type","text/xml; charset=utf-8");
            c.setRequestProperty("SOAPACTION","\""+service+"#Browse\"");
            try(OutputStream out=c.getOutputStream()){out.write(xml.getBytes("UTF-8"));}
            Element response=parse(new String(read(c,4194304),"UTF-8")).getDocumentElement();
            total=Integer.parseInt(field(response,"TotalMatches"));
            int count=Integer.parseInt(field(response,"NumberReturned"));if(count<=0)break;
            offset+=count;
            Element root=parse(field(response,"Result").trim()).getDocumentElement();
            NodeList entries=root.getChildNodes();
            for(int i=0;i<entries.getLength();i++){
                if(!(entries.item(i) instanceof Element))continue;
                Element e=(Element)entries.item(i);
                if("container".equals(e.getLocalName())){browse(e.getAttribute("id"),depth+1);continue;}
                if(!field(e,"class").contains("imageItem"))continue;
                Photo p=new Photo();p.title=field(e,"title").replaceAll("[^a-zA-Z0-9._-]","_");
                String date=field(e,"date");
                if(date.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}.*"))p.date=date.substring(0,10);
                if(!p.title.matches("(?i).*\\.jpe?g"))p.title+=".jpg";
                NodeList urls=e.getElementsByTagNameNS("*","res");
                for(int j=0;j<urls.getLength();j++){
                    Element r=(Element)urls.item(j);String u=r.getTextContent().trim();
                    String info=r.getAttribute("protocolInfo");
                    if(!info.contains("image/jpeg"))continue;
                    if(info.contains("JPEG_TN")){p.thumb=u;continue;}
                    if(info.contains("JPEG_LRG"))p.large=u;
                    int score=u.contains("/ORG_")?4:info.endsWith(":*")?3:info.contains("JPEG_LRG")?2:1;
                    if(score>p.score){p.url=u;p.score=score;}
                }
                if(p.score>0)photos.add(p);
            }
        }while(offset<total);
    }
}
