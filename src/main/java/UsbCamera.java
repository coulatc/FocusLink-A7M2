package cn.focuslink.camera;

import android.app.PendingIntent;
import android.content.*;
import android.hardware.usb.*;
import android.os.*;
import android.util.Log;
import java.io.*;
import java.util.*;
import java.nio.*;
import org.json.*;

final class UsbCamera extends BroadcastReceiver {
    static final String TAG="FocusUsb";
    static final int OBJECT=0xffffc001,VIEW=0xffffc002;
    final Main main;
    final UsbManager manager;
    final UsbDevice device;
    final String action;
    final Main.Session s;
    final Handler handler=new Handler(Looper.getMainLooper());
    UsbDeviceConnection link;
    UsbInterface face;
    UsbEndpoint in,out;
    UsbPtp ptp;
    boolean opened,streaming,loggedFrame,halted;
    long nextCheck,stallStart;
    int errors;
    static UsbDevice find(Main a){
        UsbManager m=a.getSystemService(UsbManager.class);
        if(m!=null)for(UsbDevice d:m.getDeviceList().values())
            if(d.getVendorId()==0x054c&&d.getProductId()==0x0a6a)return d;
        return null;
    }
    UsbCamera(Main a,Main.Session session,UsbDevice d){
        main=a;s=session;device=d;manager=a.getSystemService(UsbManager.class);
        lens=a.getSharedPreferences("usb-aperture",Context.MODE_PRIVATE);
        minF=lens.getInt("min",180);
        maxF=lens.getInt("max",1600);
        action=a.getPackageName()+".USB."+UUID.randomUUID();
    }
    void request(){
        IntentFilter events=new IntentFilter(action);
        events.addAction(UsbManager.ACTION_USB_DEVICE_DETACHED);
        if(Build.VERSION.SDK_INT>=33)main.registerReceiver(this,events,Context.RECEIVER_NOT_EXPORTED);
        else main.registerReceiver(this,events);
        if(manager.hasPermission(device)){connect();return;}
        s.message("status","请允许光屿访问 USB 相机");
        PendingIntent callback=PendingIntent.getBroadcast(main,0,new Intent(action).setPackage(main.getPackageName()),
            PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_ONE_SHOT);
        manager.requestPermission(device,callback);
    }
    public void onReceive(Context c,Intent intent){
        if(!s.active())return;
        if(action.equals(intent.getAction())){
            if(manager.hasPermission(device))connect();else fail("未取得 USB 访问权限，请重新连接");
        }else if(UsbManager.ACTION_USB_DEVICE_DETACHED.equals(intent.getAction())){
            UsbDevice d=intent.getParcelableExtra(UsbManager.EXTRA_DEVICE);
            if(device.equals(d))fail("USB 相机已断开");
        }
    }
    void fail(String reason){
        Log.w(TAG,reason);
        main.runOnUiThread(()->{if(s.active()){main.disconnect();main.emit(null,"fail",reason);}});
    }
    void close(){
        handler.removeCallbacksAndMessages(null);
        try{main.unregisterReceiver(this);}catch(IllegalArgumentException ignored){}
        main.queue.execute(()->{
            if(link==null)return;
            releaseQuietly();
            try{if(opened)ptp.get(0x1003);}catch(Exception ignored){}
            try{link.releaseInterface(face);}finally{link.close();}
        });
    }
    void connect(){
        s.message("status","正在与 USB 相机握手…");
        s.later(()->{
            try{
                for(int i=0;i<device.getInterfaceCount();i++){
                    UsbInterface f=device.getInterface(i);
                    if(f.getInterfaceClass()!=6)continue;
                    face=f;
                    for(int j=0;j<f.getEndpointCount();j++){
                        UsbEndpoint ep=f.getEndpoint(j);
                        if(ep.getType()!=UsbConstants.USB_ENDPOINT_XFER_BULK)continue;
                        if(ep.getDirection()==UsbConstants.USB_DIR_IN)in=ep;else out=ep;
                    }
                    break;
                }
                if(in==null||out==null)throw new IOException("请选择电脑遥控模式");
                link=manager.openDevice(device);
                if(link==null||!link.claimInterface(face,true))throw new IOException("USB 接口被占用");
                // Clear ENDPOINT_HALT left by a previous host session before OpenSession.
                for(UsbEndpoint ep:new UsbEndpoint[]{in,out}){
                    int rc=link.controlTransfer(0x02,1,0,ep.getAddress(),null,0,600);
                    Log.i(TAG,"endpoint "+ep.getAddress()+" clear "+rc);
                }
                ptp=new UsbPtp(new UsbPtp.Pipe(){
                    public int read(byte[] b,int n){
                        int size=link.bulkTransfer(in,b,0,n,3000);
                        if(size<0&&s.active()){
                            link.controlTransfer(0x02,1,0,in.getAddress(),null,0,600);
                            size=link.bulkTransfer(in,b,0,n,1500);
                        }
                        return size;
                    }
                    public int write(byte[] b){
                        int op=UsbPtp.le(b).getShort(6)&65535;
                        int sent=link.bulkTransfer(out,b,0,b.length,2500);
                        if(!opened||!loggedFrame||sent!=b.length)Log.i(TAG,"op "+Integer.toHexString(op)+" sent "+sent);
                        return sent;
                    }
                });
                Log.i(TAG,"USB claimed");
                try{ptp.get(0x1002,1);}catch(UsbPtp.Response e){
                    if(e.code!=0x201e)throw e;
                    ptp.get(0x1003);ptp.sequence=0;ptp.get(0x1002,1);
                }
                opened=true;
                ptp.get(0x9201,1,0,0);ptp.get(0x9201,2,0,0);
                try{ptp.get(0x9202,300,1);}catch(UsbPtp.Response e){ptp.get(0x9202,200);}
                ptp.get(0x9201,3,0,0);ptp.get(0x1001);
                Log.i(TAG,"Sony session ready");
                s.message("ready",0,"remote",true,"usb");
                startView();tick();
            }catch(Exception e){fail("USB 联机失败 · "+e.getMessage());}
        });
    }
    void startView()throws Exception{
        s.message("previewStarting");
        try{
            try{ptp.put(0x9207,0xd2c1,UsbPtp.word(2));SystemClock.sleep(150);}
            finally{ptp.put(0x9207,0xd2c1,UsbPtp.word(1));}
        }catch(UsbPtp.Response ignored){}
        SystemClock.sleep(650);
        Map<Integer,Integer> p=props();
        Log.i(TAG,"awake LV="+p.get(0xd221)+" speed="+p.get(0xd20d)+" f="+p.get(0x5007)+" battery="+p.get(0xd218)+" pending="+p.get(0xd215));
        if(p.getOrDefault(0xd221,1)==0){
            try{ptp.put(0x9205,0xd221,new byte[]{1});SystemClock.sleep(850);}
            catch(UsbPtp.Response ignored){}
        }
        streaming=true;errors=0;
        if(halted){halted=false;tick();}
    }
    // A7 II reports full numeric ranges for lens and shutter. Use nominal stops
    // for the ruler and verify each physical step against the actual body.
    static final int F=0x5007,S=0xd20d,ISO=0xd21e,WB=0x5005,EV=0x5010;
    static final int EV_LIMIT=5*3; // 1/3 EV per step
    static final int[] apertures={100,110,120,140,160,180,200,220,250,280,320,350,400,450,500,560,630,710,800,900,1000,1100,1300,1400,1600,1800,2000,2200,2500,2900,3200,3600,4000,4500,5100,5700,6400};
    static final int[] speeds={4,5,6,8,10,13,16,20,25,32,40,50,60,80,100,125,160,200,250,320,400,500,640,800,1000,1250,1600,2000,2500,3200,4000,5000,6400,8000};
    static final int[] wbCodes={2,4,0x8011,0x8010,6,0x8001,0x8002,0x8003,0x8004,7};
    static final String[] wbLabels={"AUTO","日光","阴影","阴天","白炽灯","荧光灯 · 暖白","荧光灯 · 冷白","荧光灯 · 日白","荧光灯 · 日光","闪光灯"};
    final Map<Integer,Integer> flags=new HashMap<>();
    final Map<Integer,List<Integer>> enums=new HashMap<>();
    final Map<String,List<Integer>> choices=new HashMap<>();
    final SharedPreferences lens;
    int minF,maxF;
    void saveRange(int low,int high){
        if(low<=0||low>=high)return;
        minF=low;maxF=high;
        lens.edit().putInt("min",low).putInt("max",high).apply();
    }
    int moveAperture(int distance)throws Exception{
        Map<Integer,Integer> p=props();
        if(!s.active()||!writable(F,p)||(p.getOrDefault(0xd215,0)&0x8000)!=0)
            throw new IOException("请在 A 或 M 档待机时检测");
        int before=p.get(F);
        ptp.put(0x9207,F,new byte[]{(byte)distance});
        long start=SystemClock.elapsedRealtime();
        int last=before;
        long changed=start;
        while(s.active()&&SystemClock.elapsedRealtime()-start<3500){
            SystemClock.sleep(90);
            int now=props().getOrDefault(F,0);
            if(now<=0)throw new IOException("请检查镜头连接");
            if(now!=last){last=now;changed=SystemClock.elapsedRealtime();}
            if(last!=before&&SystemClock.elapsedRealtime()-changed>450)break;
        }
        Log.i(TAG,"lens "+distance+" "+before+" -> "+last);
        return last;
    }
    void detectRange()throws Exception{
        Map<Integer,Integer> p=props();
        int original=p.getOrDefault(F,0);
        int base=Arrays.binarySearch(apertures,original);
        if(!writable(F,p)||base<0)throw new IOException("请在 A 或 M 档检测");
        int lo,hi;
        try{
            lo=moveAperture(-48);
            hi=moveAperture(48);
        }finally{
            if(s.active()){
                int now=props().getOrDefault(F,0);
                int at=Arrays.binarySearch(apertures,now);
                if(at>=0&&at!=base)now=moveAperture(base-at);
                refresh();
                if(now!=original)throw new IOException("请手动恢复 F"+label(F,original));
            }
        }
        if(!s.active())return;
        if(lo<=0||lo>original||hi<original||hi<=lo)throw new IOException("未能确认镜头范围");
        saveRange(lo,hi);
        refresh();
    }
    static int code(String key)throws IOException{
        switch(key){
            case "FNumber":return F;
            case "ShutterSpeed":return S;
            case "IsoSpeedRate":return ISO;
            case "WhiteBalance":return WB;
            case "EV":return EV;
            default:throw new IOException("未知参数");
        }
    }
    static int stop(int k,int raw){
        if(k==EV)return Math.round(raw*.003f);
        if(k!=S)return raw;
        int n=raw>>>16,d=raw&65535;
        if(n==0||d==0)return 0;
        return n==1&&d>=4?d:-Math.round(n*10f/d);
    }
    static String label(int k,int v){
        if(k==F)return String.valueOf(v/100f);
        if(k==S)return v>0?"1/"+v:v==0?"BULB":(-v/10f)+"秒";
        if(k==ISO)return v==0xffffff?"AUTO":String.valueOf(v);
        for(int i=0;i<wbCodes.length;i++)if(wbCodes[i]==v)return wbLabels[i];
        return "自定义";
    }
    boolean writable(int k,Map<Integer,Integer> p){
        int mode=p.getOrDefault(0x500e,0);
        if(!p.containsKey(k)||(flags.getOrDefault(k,0)>>8)!=1)return false;
        if(k==F)return mode==1||mode==3;
        if(k==S)return (mode==1||mode==4)&&stop(k,p.get(k))!=0;
        if(k==EV)return mode!=1||p.getOrDefault(ISO,0)==0xffffff;
        return true;
    }
    void option(JSONObject opts,String key,Map<Integer,Integer> p)throws Exception{
        int k=code(key);
        if(!p.containsKey(k))return;
        int now=stop(k,p.get(k));
        List<Integer> values=new ArrayList<>(),reported=enums.getOrDefault(k,Collections.emptyList());
        if(k==F){
            if(now<=0)return;
            if(reported.size()>1&&reported.contains(now)){
                for(int v:reported)if(v>0&&!values.contains(v))values.add(v);
                Collections.sort(values);
            }else{
                if(now<minF||now>maxF)saveRange(Math.min(minF,now),Math.max(maxF,now));
                values.add(minF);
                for(int v:apertures)if(v>minF&&v<maxF)values.add(v);
                values.add(maxF);
            }
        }
        if(k==S){
            for(int v:new int[]{300,250,200,150,130,100,80,60,50,40,32,25,20,16,13,10,8,6,5,4,3})values.add(-v);
            for(int v:speeds)values.add(v);
            Collections.sort(values);
        }
        if(k==WB){for(int v:wbCodes)if(reported.contains(v))values.add(v);}
        if(k==ISO){
            values=UsbPtp.isoStops(reported);
            if(!values.contains(now))return;
        }
        boolean enabled=writable(k,p)&&values.size()>1;
        if(!values.contains(now)){
            if(k==S||k==F){values.add(now);Collections.sort(values);}
            else {values.add(0,now);enabled=false;}
        }
        JSONArray items=new JSONArray();
        for(int v:values)items.put(label(k,v));
        if(enabled)choices.put(key,values);
        opts.put(key,new JSONObject().put("now",label(k,now)).put("enabled",enabled).put("values",items));
    }
    Map<Integer,Integer> props()throws IOException{return UsbPtp.properties(ptp.get(0x9209));}
    void previewDuringAdjustment()throws IOException{
        if(!streaming||!s.webVisible())return;
        try{s.message("frame",Main.encode(UsbPtp.jpeg(ptp.get(0x1009,VIEW))));}
        catch(UsbPtp.Response e){if(e.code!=0x200f&&e.code!=0x2019)throw e;}
    }
    // The 7M2 treats ISO and EV ControlDeviceB writes as single steps. Send a
    // paced group and wait for the delayed property snapshot before correcting.
    int stepIndex(int key,List<Integer> stops,Map<Integer,Integer> p)throws IOException{
        if(!p.containsKey(key))throw new IOException("相机未返回参数");
        int value=stop(key,p.get(key));
        if(key==EV)return value;
        int index=stops.indexOf(value);
        if(index<0)throw new IOException("当前 ISO 档位不在列表内");
        return index;
    }
    void pacedSteps(int key,List<Integer> stops,int target)throws Exception{
        long start=SystemClock.elapsedRealtime();
        Map<Integer,Integer> p=props();
        for(int pass=0;pass<10&&s.active();pass++){
            int current=stepIndex(key,stops,p);
            if(current==target)return;
            int count=Math.abs(target-current);
            if(count>(key==EV?2*EV_LIMIT:stops.size())||!writable(key,p))break;
            byte[] direction={(byte)Integer.compare(target,current)};
            for(int j=0;j<count;j++){
                if(!s.active()||!writable(key,p)||(p.getOrDefault(0xd215,0)&0x8000)!=0)
                    throw new IOException("机身忙，已停止调节曝光");
                ptp.put(0x9207,key,direction);
                if(j+1<count){
                    for(int frame=0;frame<3;frame++){
                        SystemClock.sleep(pass==0?90:145);
                        previewDuringAdjustment();
                    }
                    p=props();
                    if(stepIndex(key,stops,p)==target)break;
                }
            }
            long end=SystemClock.elapsedRealtime();
            int next=current;
            while(s.active()&&SystemClock.elapsedRealtime()-end<1850){
                SystemClock.sleep(85);
                p=props();
                int sample=stepIndex(key,stops,p);
                next=sample;
                if(next==target){
                    Log.i(TAG,"step "+key+" target="+target+" groups="+(pass+1)+" ms="+(SystemClock.elapsedRealtime()-start));
                    return;
                }
                if((p.getOrDefault(0xd215,0)&0x8000)!=0||!writable(key,p))break;
                previewDuringAdjustment();
            }
            if(next==current||Math.abs(target-next)>=count||Integer.signum(target-next)!=direction[0])break;
        }
        throw new IOException((key==ISO?"ISO":"曝光补偿")+"未到目标档位，已同步机身值");
    }
    void adjust(String key,int index)throws Exception{
        int k=code(key);
        List<Integer> list=choices.get(key);
        if(k==EV?index< -EV_LIMIT||index>EV_LIMIT:list==null||index<0||index>=list.size())throw new IOException("档位不可用");
        int target=k==EV?index:list.get(index);
        try{
            if(k==EV||k==ISO){pacedSteps(k,list,index);return;}
            Map<Integer,Integer> p=props();
            for(int i=0;i<3&&s.active();i++){
                int current=stop(k,p.getOrDefault(k,0));
                if(current==target)return;
                if(!writable(k,p)||(p.getOrDefault(0xd215,0)&0x8000)!=0)break;
                int from=list.indexOf(current),to=index;
                if(from<0)break;
                int dir=Integer.compare(to,from);
                if(k==WB)ptp.put(0x9205,k,UsbPtp.word(target));
                else {
                    // Sony ControlDeviceB accepts a signed detent count. Send the full
                    // distance once; never replay it on a stale property snapshot.
                    int distance=to-from;
                    if(Math.abs(distance)>127)break;
                    ptp.put(0x9207,k,new byte[]{(byte)distance});
                }
                int next=current;
                long start=SystemClock.elapsedRealtime(),stable=start,frameTime=start;
                while(s.active()&&SystemClock.elapsedRealtime()-start<3200){
                    SystemClock.sleep(45);
                    p=props();
                    int sample=stop(k,p.get(k));
                    long now=SystemClock.elapsedRealtime();
                    if(sample!=next){next=sample;stable=now;}
                    if(next==target){
                        Log.i(TAG,"adjust "+key+" "+current+" -> "+next+" in "+(now-start)+"ms");
                        return;
                    }
                    if((p.getOrDefault(0xd215,0)&0x8000)!=0||!writable(k,p))break;
                    if(next!=current&&now-stable>=450)break;
                    if(streaming&&s.webVisible()&&now-frameTime>=90){
                        frameTime=now;
                        previewDuringAdjustment();
                    }
                }
                if(!s.active())return;
                if(k==F&&next==current&&writable(k,p)&&(p.getOrDefault(0xd215,0)&0x8000)==0){
                    if(dir>0)saveRange(minF,current);else saveRange(current,maxF);
                    s.message("note","已到镜头光圈限位 · F"+label(F,current));
                    return;
                }
                if(k==WB||next==current)break;
                int at=list.indexOf(next);
                if(Math.abs(to-at)>=Math.abs(to-from)||Integer.compare(to,at)!=dir)break;

            }
            throw new IOException("该档位不可用，已同步机身实际值");
        }finally{if(s.active())refresh();}
    }
    void refresh()throws Exception{
        flags.clear();enums.clear();choices.clear();
        Map<Integer,Integer> p=UsbPtp.properties(ptp.get(0x9209),flags,enums);
        JSONObject opts=new JSONObject();
        int battery=p.getOrDefault(0xd218,-1);
        for(String key:new String[]{"FNumber","ShutterSpeed","IsoSpeedRate","WhiteBalance"})option(opts,key,p);
        s.controls.available.clear();
        if(isAF(p)){
            s.controls.available.add("actHalfPressShutter");
            if(p.containsKey(0xd2dc))s.controls.available.add("setTouchAFPosition");
        }
        else if(halfHeld)releaseQuietly();
        if(writable(EV,p))s.controls.available.add("setExposureCompensation");
        boolean capture=p.containsKey(0xd215);
        if(capture)s.controls.available.add("actTakePicture");
        JSONArray methods=new JSONArray(s.controls.available);
        JSONArray ev=null;
        if(p.containsKey(EV))ev=new JSONArray().put(stop(EV,p.get(EV))).put(EV_LIMIT).put(-EV_LIMIT).put(1);
        s.message("controls",methods,methods,opts,"USB · PC Remote","",ev);
        s.message("state","IDLE",battery>=0&&battery<=100?battery+"%":"");
        if(!loggedFrame)Log.i(TAG,"properties="+p.size()+" monitor="+opts.length()+" shutter="+capture);
        if(capture&&(p.get(0xd215)&0x8000)!=0)receivePhotos();
    }
    void tick(){
        if(!s.active())return;
        long now=SystemClock.elapsedRealtime();
        try{
            if(now>=nextCheck){refresh();nextCheck=SystemClock.elapsedRealtime()+950;}
            if(streaming&&s.webVisible()){
                byte[] frame;
                try{frame=UsbPtp.jpeg(ptp.get(0x1009,VIEW));}
                catch(UsbPtp.Response e){
                    // The body temporarily suspends the live object while writing a shot.
                    if(e.code!=0x200f&&e.code!=0x2019)throw e;
                    if(stallStart==0)stallStart=now;
                    nextCheck=0;
                    if(now-stallStart>15000){streaming=false;s.message("live",false);}
                    handler.postDelayed(()->s.later(this::tick),230);
                    return;
                }
                if(stallStart!=0)Log.i(TAG,"preview resumed");
                stallStart=0;
                if(!loggedFrame){Log.i(TAG,"live JPEG bytes="+frame.length);loggedFrame=true;}
                s.message("frame",Main.encode(frame));
            }
            errors=0;
        }catch(Exception e){
            Log.w(TAG,"poll "+e.getMessage());
            if(++errors>=2){
                streaming=false;halted=true;s.message("live",false);
                s.message("note","USB 通信中断，请检查数据线并重新连接");return;
            }
        }
        handler.postDelayed(()->s.later(this::tick),streaming?Math.max(15,100-(SystemClock.elapsedRealtime()-now)):700);
    }
    boolean halfHeld,pulse;
    static boolean isAF(Map<Integer,Integer> p){
        int mode=p.getOrDefault(0x500a,0);
        return mode!=0&&mode!=1;
    }
    void half(boolean down)throws IOException{
        if(halfHeld==down)return;
        if(down){
            Map<Integer,Integer> p=props();
            if(!isAF(p))throw new IOException("请将镜头和机身切到自动对焦");
            if((p.getOrDefault(0xd215,0)&0x8000)!=0)throw new IOException("正在接收照片");
        }
        ptp.put(0x9207,0xd2c1,UsbPtp.word(down?2:1));
        halfHeld=down;
        if(!pulse||!down)s.message("usbHalf",down);
        Log.i(TAG,"focus half="+down);
        nextCheck=0;
    }
    void releaseQuietly(){
        try{half(false);}catch(IOException e){Log.w(TAG,"focus release "+e.getMessage());}
    }
    void autofocus(int ticket,int point,boolean move)throws Exception{
        if(halfHeld||!streaming||!s.webVisible())return;
        try{
            pulse=true;
            if(move){
                if(!props().containsKey(0xd2dc))throw new IOException("机身未开放对焦点移动");
                int target=UsbPtp.focusPoint(point);
                ptp.put(0x9207,0xd2dc,UsbPtp.le(new byte[4]).putInt(target).array());
                boolean confirmed=false;
                for(int i=0;i<14&&s.active()&&s.focusTicket==ticket;i++){
                    SystemClock.sleep(90);
                    int pos=props().getOrDefault(0xd2dc,-1);
                    if(Math.abs((pos>>>16)-(target>>>16))<=8&&Math.abs((pos&65535)-(target&65535))<=8){
                        confirmed=true;break;
                    }
                    previewDuringAdjustment();
                }
                if(!confirmed)throw new IOException("未确认对焦点移动，请检查自由点模式");
            }
            if(!s.active()||s.focusTicket!=ticket)return;
            half(true);
            long start=SystemClock.elapsedRealtime();
            int result=1;
            while(s.active()&&s.webVisible()&&ticket==s.focusTicket&&SystemClock.elapsedRealtime()-start<2300){
                SystemClock.sleep(100);
                Map<Integer,Integer> p=props();
                result=p.getOrDefault(0xd213,0);
                if(result==2||(p.getOrDefault(0xd215,0)&0x8000)!=0)break;
                try{s.message("frame",Main.encode(UsbPtp.jpeg(ptp.get(0x1009,VIEW))));}
                catch(UsbPtp.Response e){if(e.code!=0x200f&&e.code!=0x2019)throw e;}
            }
            Log.i(TAG,"focus result="+result);
            if(ticket==s.focusTicket)s.message("usbAf",(move?"触点":"机身对焦区")+(result==2?"已合焦":"未确认合焦"));
        }finally{pulse=false;half(false);}
    }
    void capture()throws Exception{
        if((props().getOrDefault(0xd215,0)&0x8000)!=0)receivePhotos();
        s.controls.check();
        try{
            if(!halfHeld){ptp.put(0x9207,0xd2c1,UsbPtp.word(2));SystemClock.sleep(300);}
            try{ptp.put(0x9207,0xd2c2,UsbPtp.word(2));SystemClock.sleep(300);}
            finally{ptp.put(0x9207,0xd2c2,UsbPtp.word(1));}
        }finally{if(halfHeld)half(false);else ptp.put(0x9207,0xd2c1,UsbPtp.word(1));}
        long until=SystemClock.elapsedRealtime()+15000;
        while(s.active()&&SystemClock.elapsedRealtime()<until){
            SystemClock.sleep(200);
            if((props().getOrDefault(0xd215,0)&0x8000)!=0){receivePhotos();return;}
        }
        throw new IOException("未收到照片，请检查合焦及机身状态");
    }
    void receivePhotos()throws Exception{
        try{
            String received=download();
            // The next ARW may become ready a short time after the JPEG leaves RAM.
            for(int i=0;i<6&&s.active();i++){
                SystemClock.sleep(100);
                if((props().getOrDefault(0xd215,0)&0x8000)!=0){
                    received+=" + "+download();break;
                }
            }
            s.message("note","已保存 "+received);
            stallStart=SystemClock.elapsedRealtime();
        }catch(Exception e){
            s.message("note","USB 保存失败 · "+e.getMessage());throw e;
        }finally{s.message("usbTransfer","");}
    }
    String download()throws Exception{
        ByteBuffer info=UsbPtp.le(ptp.get(0x1008,OBJECT));
        info.position(4);int format=info.getShort()&65535;info.getShort();int size=info.getInt();
        if(size<=0||size>134217728)throw new IOException("USB 照片大小无效");
        boolean raw=format!=0x3801;
        if(info.limit()>53){
            info.position(52);int chars=info.get()&255;
            if(chars>1&&info.remaining()>=2*(chars-1)){
                String name=new String(info.array(),53,2*(chars-1),"UTF-16LE").toLowerCase(Locale.ROOT);
                if(name.endsWith(".arw"))raw=true;
                else if(name.endsWith(".jpg")||name.endsWith(".jpeg"))raw=false;
            }
        }
        Log.i(TAG,"object format="+Integer.toHexString(format)+" bytes="+size);
        s.message("usbTransfer",raw?"RAW":"JPEG");
        s.save("GY_USB_"+System.currentTimeMillis()+(raw?".arw":".jpg"),null,OBJECT,size);
        Log.i(TAG,"USB saved "+size);
        return raw?"RAW":"JPEG";
    }
}
