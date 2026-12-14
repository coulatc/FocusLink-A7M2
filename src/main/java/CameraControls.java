package cn.focuslink.camera;

import android.os.SystemClock;
import java.util.*;
import java.io.*;
import org.json.*;

// All camera commands use the session's serial executor.
final class CameraControls {
    final Main.Session s;
    final Set<String> available=new TreeSet<>(),supported=new TreeSet<>();
    final Map<String,JSONArray> choices=new LinkedHashMap<>();
    static final List<String> settings=Arrays.asList("ShootMode","ExposureMode","IsoSpeedRate","FNumber",
        "ShutterSpeed","WhiteBalance","FocusMode","FlashMode","StillSize","StillQuality","PostviewImageSize","SelfTimer");
    String program="",eventVersion="1.3",state="",battery="",flashes="";
    volatile boolean cancel,polling;
    CameraControls(Main.Session session){s=session;}
    JSONArray call(String method,Object... args)throws Exception{return s.rpc(method,args);}
    void send(String key,Object... args){s.message(key,args);}
    void readList(JSONArray list){
        available.clear();
        for(int i=0;i<list.length();i++)available.add(list.optString(i));
        supported.addAll(available);
    }
    void identify(){
        try{
            JSONArray info=call("getApplicationInfo");
            program=info.optString(0)+" "+info.optString(1);
        }catch(Exception ignored){}
        try{
            JSONArray table=call("getMethodTypes","1.0");
            for(int i=0;i<table.length();i++){
                JSONArray method=table.optJSONArray(i);if(method==null)continue;
                supported.add(method.getString(0));
            }
        }catch(Exception ignored){}
        try{flashes=call("getSupportedFlashMode").getJSONArray(0).join(" / ").replace("\"","");}catch(Exception ignored){}
    }
    int revision;
    void readOption(String key,JSONObject options){
            if(!available.contains("getAvailable"+key))return;
            try{
                JSONArray data=call("getAvailable"+key);
                Object current=data.get(0);
                JSONArray list=data.optJSONArray(1);
                if(key.equals("StillQuality")){
                    list=data.getJSONObject(0).getJSONArray("candidate");
                    current=data.getJSONObject(0).get("stillQuality");
                }
                if(list==null)return;
                JSONArray titles=new JSONArray();
                for(int j=0;j<list.length();j++)titles.put(label(list.get(j)));
                options.put(key,new JSONObject().put("now",label(current)).put("values",titles)
                    .put("enabled",available.contains("set"+key)));
                choices.put(key,list);
            }catch(Exception ignored){}
    }
    JSONArray readExposure(){
        if(available.contains("getAvailableExposureCompensation"))try{return call("getAvailableExposureCompensation");}catch(Exception ignored){}
        return null;
    }
    void publish(JSONObject options,JSONArray ev){
        send("controls",new JSONArray(available),new JSONArray(supported),options,program,flashes,ev);
    }
    void refresh()throws Exception{
        readList(call("getAvailableApiList").getJSONArray(0));
        revision++;
        choices.clear();
        JSONObject options=new JSONObject();
        for(String key:settings)readOption(key,options);
        publish(options,readExposure());
    }
    // Yield between reads so a shutter press doesn't wait for every parameter.
    void warmUp(){
        int token=++revision;
        publish(new JSONObject(),null);
        s.later(()->{
            if(token!=revision){finishWarmUp();return;}
            poll();
            if(token!=revision){finishWarmUp();return;}
            JSONArray ev=readExposure();
            JSONObject options=new JSONObject();
            publish(options,ev);
            List<String> keys=new ArrayList<>(Arrays.asList("FNumber","ShutterSpeed","IsoSpeedRate","WhiteBalance","FocusMode"));
            for(String k:settings)if(!keys.contains(k))keys.add(k);
            warmNext(token,keys.iterator(),options);
        });
    }
    void warmNext(int token,Iterator<String> keys,JSONObject options){
        s.later(()->{
            if(token!=revision){finishWarmUp();return;}
            if(keys.hasNext()){
                String key=keys.next();
                readOption(key,options);
                if(options.has(key))send("newOption",key,options.optJSONObject(key));
                warmNext(token,keys,options);
            }else finishWarmUp();
        });
    }
    void finishWarmUp(){
        identify();
        send("metadata",new JSONArray(supported),program,flashes);
        Main.timing(s.started,"controls");
    }
    String label(Object v){
        if(!(v instanceof JSONObject))return String.valueOf(v);
        JSONObject o=(JSONObject)v;
        if(o.has("whiteBalanceMode"))return o.optString("whiteBalanceMode");
        if(o.has("aspect"))return o.optString("aspect")+" · "+o.optString("size");
        return o.toString();
    }
    void must(String method)throws IOException{
        if(!available.contains(method))throw new IOException("当前模式不可用 · "+method);
    }
    void set(String key,int index)throws Exception{
        if(!choices.containsKey(key))throw new IOException("请刷新可用参数");
        String method="set"+key;must(method);
        Object value=choices.get(key).get(index);
        if(key.equals("WhiteBalance"))call(method,label(value),false,0);
        else if(key.equals("StillSize")){
            JSONObject size=(JSONObject)value;call(method,size.getString("aspect"),size.getString("size"));
        }else if(key.equals("StillQuality"))call(method,new JSONObject().put("stillQuality",value));
        else call(method,value);
        SystemClock.sleep(key.equals("ShootMode")?650:180);
        refresh();
    }
    String batteryLevel(Object item){
        if(item instanceof JSONArray){
            JSONArray list=(JSONArray)item;
            for(int j=0;j<list.length();j++){
                String result=batteryLevel(list.opt(j));
                if(result!=null)return result;
            }
        }else if(item instanceof JSONObject){
            JSONObject b=(JSONObject)item;
            if(b.has("batteryInfo"))return batteryLevel(b.opt("batteryInfo"));
            int n=b.optInt("levelNumer",-1),d=b.optInt("levelDenom",0);
            if(n>=0&&n<=d&&d>0)return d==100?n+"%":n+"/"+d;
            if("batteryInfo".equals(b.optString("type"))){
                int p=b.optInt("batteryLevel",-1);
                if(p>=0&&p<=100)return p+"%";
            }
        }
        return null;
    }
    void poll(){
        try{
            if(!available.contains("getEvent"))return;
            JSONArray events;
            // Some cameras list only the newest version even when 1.3 works.
            while(true){
                try{events=s.versioned("getEvent",eventVersion,false);break;}
                catch(IOException ex){
                    if(!String.valueOf(ex.getMessage()).startsWith("getEvent [")||eventVersion.equals("1.0"))return;
                    eventVersion=eventVersion.equals("1.3")?"1.2":"1.0";
                }
            }
            String level=batteryLevel(events);
            if(level!=null)battery=level;
            boolean change=false;
            for(int i=0;i<events.length();i++){
                JSONObject obj=events.optJSONObject(i);if(obj==null)continue;
                String type=obj.optString("type");
                if(type.equals("cameraStatus"))state=obj.optString("cameraStatus");
                if(type.equals("availableApiList")&&obj.has("names")){
                    JSONArray names=obj.getJSONArray("names");
                    Set<String> now=new TreeSet<>();for(int j=0;j<names.length();j++)now.add(names.optString(j));
                    change=!now.equals(available);
                }
                if(type.equals("exposureCompensation")&&obj.has("currentExposureCompensation"))
                    send("evIndex",obj.optInt("currentExposureCompensation"));
                for(String name:settings){
                    String field="current"+name;
                    if(obj.has(field))send("value",name,label(obj.get(field)));
                }
            }
            send("state",state,battery);
            if(change&&!state.equals("StillCapturing"))refresh();
        }catch(Exception ignored){}finally{polling=false;}
    }
    void check()throws IOException{if(cancel||!s.active())throw new IOException("拍摄已停止");}
    void waitUntil(long end)throws IOException{
        int last=-1;
        while(SystemClock.elapsedRealtime()<end){
            check();
            long ms=end-SystemClock.elapsedRealtime();
            int left=(int)((ms+999)/1000);
            if(last!=left){last=left;send("remaining",left);}
            SystemClock.sleep(Math.max(1,Math.min(100,ms)));
        }
        check();send("remaining",0);
    }
    void capture()throws Exception{
        check();
        if(s.usb!=null){s.usb.capture();return;}
        JSONArray reply;
        String next="actTakePicture";
        while(true){
            try{reply=call(next);break;}
            catch(IOException ex){
                if(!String.valueOf(ex.getMessage()).contains("[40403")||!supported.contains("awaitTakePicture"))throw ex;
                check();next="awaitTakePicture";
            }
        }
        JSONArray urls=reply.optJSONArray(0);
        if(urls==null||urls.length()==0||urls.optString(0).isEmpty())throw new IOException("已触发快门，未收到回传照片，请检查存储卡");
        s.save("GY_"+System.currentTimeMillis()+".jpg",urls.getString(0),0);
    }
    void series(int delay,int count,int interval,int step)throws Exception{
        if(delay<0||delay>3600||count<1||count>999||interval<1||interval>3600||step<0||step>3)
            throw new IOException("拍摄参数超出范围");
        must("actTakePicture");
        int original=0,delta=0;
        if(step>0){
            must("setExposureCompensation");
            JSONArray ev=call("getAvailableExposureCompensation");
            original=ev.getInt(0);delta=step*(ev.getInt(3)==1?3:2);
            if(original-delta<ev.getInt(2)||original+delta>ev.getInt(1))throw new IOException("包围曝光超出范围，请减小步长或调整 EV");
            count=3;
        }
        boolean adjusted=false;
        int completed=0;
        try{
            waitUntil(SystemClock.elapsedRealtime()+delay*1000L);
            for(int i=0;i<count;i++){
                check();
                long start=SystemClock.elapsedRealtime();
                if(step>0){
                    adjusted=true;int target=original+(i-1)*delta;
                    call("setExposureCompensation",target);SystemClock.sleep(350);
                    if(call("getExposureCompensation").getInt(0)!=target)throw new IOException("曝光补偿尚未生效");
                }
                send("progress",i+1,count);
                if(adjusted)send("evIndex",original+(i-1)*delta);
                capture();completed++;
                if(i+1<count)waitUntil(start+(step>0?1200:interval*1000L));
            }
        }finally{
            send("remaining",0);
            if(adjusted){
                try{
                    call("setExposureCompensation",original);SystemClock.sleep(250);
                    if(call("getExposureCompensation").getInt(0)!=original)throw new IOException();
                    send("evIndex",original);
                }catch(Exception e){throw new IOException("请在相机上检查 EV，未能确认恢复原值");}
            }
        }
        send("note","已保存 "+completed+" 张照片");
    }
    void action(String key,int i)throws Exception{
        if(key.startsWith("series/")){
            String[] parts=key.split("/");
            series(Integer.parseInt(parts[1]),Integer.parseInt(parts[2]),Integer.parseInt(parts[3]),i);
        }else if(key.startsWith("option/"))set(key.substring(7),i);
        else if(key.equals("refresh")){identify();refresh();poll();}
        else if(key.equals("pause")){s.pausePreview();refresh();}
        else if(key.equals("resume")){s.preview();refresh();}
        else if(key.equals("touch")){
            must("setTouchAFPosition");call("setTouchAFPosition",(i/1001)/10.0,(i%1001)/10.0);
        }else if(key.equals("tele")||key.equals("wide")){
            must("actZoom");call("actZoom",key.equals("tele")?"in":"out","1shot");
        }else if(key.equals("startMovieRec")||key.equals("stopMovieRec")||key.equals("cancelTouchAFPosition")){
            must(key);call(key);SystemClock.sleep(350);refresh();poll();
        }
    }
}
