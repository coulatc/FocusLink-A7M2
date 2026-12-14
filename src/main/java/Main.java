package cn.focuslink.camera;
import android.app.*;
import android.companion.*;
import android.content.*;
import android.net.*;
import android.net.wifi.*;
import android.os.*;
import android.provider.MediaStore;
import android.security.keystore.*;
import android.util.Base64;
import android.view.*;
import android.webkit.*;
import android.widget.*;
import org.json.*;
import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;
import java.security.KeyStore;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;

public class Main extends Activity {
    WebView web;
    Appearance appearance;
    FrameLayout frame;
    View cropLayer;
    Runnable cancelCrop;
    void styleWindow(){
        if(isDestroyed())return;
        int bg=appearance.background();
        frame.setBackgroundColor(bg);web.setBackgroundColor(bg);
        boolean light=appearance.light()&&!immersive&&cropLayer==null;
        Window w=getWindow();
        w.setNavigationBarColor(android.graphics.Color.TRANSPARENT);
        w.setNavigationBarContrastEnforced(false);
        if(Build.VERSION.SDK_INT>=30){
            WindowInsetsController c=w.getInsetsController();
            int mask=WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS|WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
            if(c!=null)c.setSystemBarsAppearance(light?mask:0,mask);
        }else{
            int mask=View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            web.setSystemUiVisibility((web.getSystemUiVisibility()&~mask)|(light?mask:0));
        }
    }
    int topInset,leftInset,rightInset;
    boolean immersive;
    void syncTopInset(){
        if(web!=null)web.evaluateJavascript("(()=>{const s=document.documentElement.style,d=window.devicePixelRatio;"+
            "s.setProperty('--safe-top',"+(immersive?0:topInset)+"/d+'px');"+
            "s.setProperty('--cut-left',"+leftInset+"/d+'px');s.setProperty('--cut-right',"+rightInset+"/d+'px')})()",null);
    }
    void applyBars(){
        if(Build.VERSION.SDK_INT>=30){
            WindowInsetsController c=getWindow().getInsetsController();
            if(c!=null){
                c.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
                if(immersive)c.hide(WindowInsets.Type.systemBars());else c.show(WindowInsets.Type.systemBars());
            }
        }else web.setSystemUiVisibility(immersive?View.SYSTEM_UI_FLAG_FULLSCREEN|View.SYSTEM_UI_FLAG_HIDE_NAVIGATION|View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY:
            View.SYSTEM_UI_FLAG_LAYOUT_STABLE|View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN);
        styleWindow();
        web.getRootView().requestApplyInsets();
        syncTopInset();
    }
    @Override public void onWindowFocusChanged(boolean focus){
        super.onWindowFocusChanged(focus);
        if(focus&&immersive&&web!=null)applyBars();
    }
    @Override public void onConfigurationChanged(android.content.res.Configuration config){
        super.onConfigurationChanged(config);
        refreshColors();
        if(web!=null)web.post(this::applyBars);
    }
    void refreshColors(){
        if(web==null||!pageReady)return;
        if(appearance.followsSystem())styleWindow();
        emit(null,"systemColors");
    }
    ConnectivityManager cm;
    SharedPreferences prefs;
    ConnectivityManager.NetworkCallback callback;
    final HotspotRetry hotspot=new HotspotRetry();
    final Handler wifiHandler=new Handler(Looper.getMainLooper());
    Runnable retryTask;
    long retryAt;
    ExecutorService queue=Executors.newSingleThreadExecutor();
    volatile Session current;
    String ssid,password,mode;
    boolean manual;
    int attempt;
    boolean pairing;
    CompanionDeviceManager companions(){return getSystemService(CompanionDeviceManager.class);}
    void unpair(){
        String mac=prefs.getString("ap","");
        if(!mac.isEmpty())try{companions().disassociate(mac);}catch(RuntimeException ignored){}
        prefs.edit().remove("ap").remove("channelMHz").apply();
    }
    protected void onCreate(Bundle state){
        super.onCreate(state);
        prefs=getSharedPreferences("pair",0);
        if(state==null)captureTap(getIntent());
        cm=getSystemService(ConnectivityManager.class);
        if(tapPending)startPairedTap();
        Window window=getWindow();
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON|WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
        window.setStatusBarColor(android.graphics.Color.TRANSPARENT);
        window.setStatusBarContrastEnforced(false);
        WindowManager.LayoutParams attrs=window.getAttributes();
        attrs.layoutInDisplayCutoutMode=Build.VERSION.SDK_INT>=30?
            WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS:
            WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        window.setAttributes(attrs);
        if(Build.VERSION.SDK_INT>=30){
            window.setDecorFitsSystemWindows(false);
            WindowInsetsController bars=window.getDecorView().getWindowInsetsController();
            if(bars!=null)bars.setSystemBarsAppearance(0,WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS);
        }else window.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE|View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN);
        appearance=new Appearance(this);
        frame=new FrameLayout(this);
        frame.setBackgroundColor(0xff111315);
        frame.setOnApplyWindowInsetsListener((v,w)->{
            int top=Build.VERSION.SDK_INT>=30?
                w.getInsetsIgnoringVisibility(WindowInsets.Type.statusBars()|WindowInsets.Type.displayCutout()).top:
                Math.max(w.getStableInsetTop(),w.getDisplayCutout()==null?0:w.getDisplayCutout().getSafeInsetTop());
            DisplayCutout cut=w.getDisplayCutout();
            int l=cut==null?0:cut.getSafeInsetLeft(),r=cut==null?0:cut.getSafeInsetRight();
            if(topInset!=top||leftInset!=l||rightInset!=r){topInset=top;leftInset=l;rightInset=r;syncTopInset();}
            if(cropLayer!=null)cropLayer.setPadding(0,top,0,0);
            if(immersive)v.setPadding(0,0,0,0);
            else v.setPadding(w.getSystemWindowInsetLeft(),0,w.getSystemWindowInsetRight(),w.getSystemWindowInsetBottom());
            return Build.VERSION.SDK_INT>=30?WindowInsets.CONSUMED:w.consumeSystemWindowInsets().consumeDisplayCutout();
        });
        web=new WebView(this);web.setBackgroundColor(0xff111315);
        frame.addView(web);setContentView(frame);
        styleWindow();
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setAllowFileAccess(false);
        web.getSettings().setAllowContentAccess(false);
        web.getSettings().setSaveFormData(false);
        web.setWebViewClient(new WebViewClient(){
            @Override public void onPageFinished(WebView v,String url){
                syncTopInset();pageReady=true;timing(joinStart,"page");
                while(!earlyEvents.isEmpty())earlyEvents.removeFirst().run();
                checkTap();
            }
            @Override public WebResourceResponse shouldInterceptRequest(WebView v,WebResourceRequest request){
                Uri uri=request.getUrl();
                if(!"preview.invalid".equals(uri.getHost()))return null;
                if("/background".equals(uri.getPath()))return appearance.image();
                Session s=current;
                byte[] bytes=s==null?null:s.previews.get(uri.toString());
                return new WebResourceResponse("image/jpeg",null,bytes==null?404:200,
                    bytes==null?"Expired":"OK",Collections.singletonMap("Cache-Control","no-store"),
                    new ByteArrayInputStream(bytes==null?new byte[0]:bytes));
            }
            public boolean shouldOverrideUrlLoading(WebView v,WebResourceRequest r){return true;}
        });
        web.addJavascriptInterface(new Bridge(),"Device");
        if(Build.VERSION.SDK_INT>=33)getOnBackInvokedDispatcher().registerOnBackInvokedCallback(0,this::back);
        web.loadUrl("file:///android_asset/index.html");
    }
    final ArrayDeque<Runnable> earlyEvents=new ArrayDeque<>();
    volatile boolean pageReady;
    boolean resumed,tapPending;
    long tapTime,joinStart;
    boolean pairedNfc;
    static void timing(long start,String stage){
        if(start!=0)android.util.Log.i("FocusLinkSpeed",stage+" +"+(SystemClock.elapsedRealtime()-start)+"ms");
    }
    // Previously authorised devices can request Wi-Fi while WebView is starting.
    boolean startPairedTap(){
        if(!tapPending||current!=null||callback!=null||pairing||Build.VERSION.SDK_INT<33)return false;
        Bridge b=new Bridge();
        String name=b.saved();
        if(!b.automatic()||name.isEmpty()||prefs.getString("ap","").isEmpty()
                ||(pendingTag!=null&&!name.equals(pendingTag.name))
                ||checkSelfPermission("android.permission.NEARBY_WIFI_DEVICES")!=0
                ||(Build.VERSION.SDK_INT>=37&&checkSelfPermission("android.permission.ACCESS_LOCAL_NETWORK")!=0))return false;
        SonyTag tag=pendingTag;
        pendingTag=null;tapPending=false;
        emit(null,"joining");
        b.join(name,tag==null?"":tag.pass,"remote",b.cameraWifi());
        return true;
    }
    SonyTag pendingTag;
    android.hardware.usb.UsbDevice pendingUsb;
    void captureTap(Intent i){
        if(android.hardware.usb.UsbManager.ACTION_USB_DEVICE_ATTACHED.equals(i.getAction())){
            if((i.getFlags()&Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY)!=0)return;
            android.hardware.usb.UsbDevice camera=UsbCamera.find(this);
            if(camera!=null&&camera.equals(i.getParcelableExtra(android.hardware.usb.UsbManager.EXTRA_DEVICE))
                    &&getSystemService(android.hardware.usb.UsbManager.class).hasPermission(camera)){
                pendingUsb=camera;
                pendingTag=null;tapPending=false;
            }
            return;
        }
        if(NfcEntry.tapped()){
            tapTime=SystemClock.elapsedRealtime();
            pendingTag=NfcEntry.consume();tapPending=true;
            return;
        }
        // Some AAR dispatches arrive as MAIN, even with a matching MIME filter.
        if(!Intent.ACTION_MAIN.equals(i.getAction())||!i.hasCategory(Intent.CATEGORY_LAUNCHER)
                ||(i.getFlags()&Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY)!=0)return;
        try{
            if(i.hasExtra(Intent.EXTRA_REFERRER)||i.hasExtra(Intent.EXTRA_REFERRER_NAME))return;
            Uri ref=getReferrer();
            if(ref==null||!"android-app".equals(ref.getScheme())||!"com.android.nfc".equals(ref.getHost()))return;
            tapTime=SystemClock.elapsedRealtime();
            pendingTag=NfcEntry.read(i);
            tapPending=true;
            android.util.Log.i("FocusLinkNfc","NFC launcher, parsed="+(pendingTag!=null));
        }catch(RuntimeException ignored){}
    }
    @Override protected void onPostResume(){
        super.onPostResume();resumed=true;checkTap();
        if(retryTask!=null&&SystemClock.elapsedRealtime()>=retryAt)retryTask.run();
        refreshColors();
    }
    @Override protected void onNewIntent(Intent intent){
        super.onNewIntent(intent);captureTap(intent);checkTap();
    }
    void checkTap(){
        if(resumed&&pageReady&&pendingUsb!=null){
            android.hardware.usb.UsbDevice attached=pendingUsb;pendingUsb=null;
            if(current==null&&callback==null&&!pairing&&attached.equals(UsbCamera.find(this))){
                android.util.Log.i("FocusUsb","USB attach launch");
                emit(null,"usbAttached");
            }
            return;
        }
        if(!resumed||!tapPending||startPairedTap()||!pageReady)return;
        SonyTag tag=pendingTag;pendingTag=null;tapPending=false;
        if(current!=null||callback!=null||pairing)return;
        Bridge bridge=new Bridge();
        if(tag==null||tag.name.equals(bridge.saved())){
            emit(null,"nfc");return;
        }
        new AlertDialog.Builder(this).setTitle("连接 NFC 相机")
            .setMessage("使用相机提供的 Wi-Fi 信息连接 "+tag.name+"？"+(bridge.saved().isEmpty()?"":"这会替换光屿 NFC 中原有的热点配置。"))
            .setNegativeButton("取消",null).setPositiveButton("保存并连接",(dialog,which)->{
                String error=bridge.configure(tag.name,tag.pass,true);
                if(error.isEmpty())emit(null,"nfc");else emit(null,"note",error);
            }).show();
    }
    void back(){
        if(cancelCrop!=null){cancelCrop.run();return;}
        web.evaluateJavascript("window.goBack ? window.goBack() : false",value->{
            if(!"true".equals(value))moveTaskToBack(true);
        });
    }
    @Override public void onBackPressed(){back();}
    void emit(Session s,String k,Object...args){
        String js="receive("+JSONObject.quote(k)+","+new JSONArray(Arrays.asList(args))+")";
        Runnable deliver=()->{if(!isDestroyed()&&(s==null||current==s)){web.evaluateJavascript(js,null); if(k.equals("note"))Toast.makeText(this,String.valueOf(args[0]),Toast.LENGTH_SHORT).show();}};
        runOnUiThread(()->{
            if(isDestroyed())return;
            if(pageReady)deliver.run();
            else if(!k.equals("frame"))earlyEvents.addLast(deliver);
        });
    }
    static String encode(byte[] b){return Base64.encodeToString(b,Base64.NO_WRAP);}
    String secret(String value,boolean encrypt)throws Exception{
        KeyStore store=KeyStore.getInstance("AndroidKeyStore");store.load(null);
        if(!store.containsAlias("wifi")){
            KeyGenerator g=KeyGenerator.getInstance("AES","AndroidKeyStore");
            g.init(new KeyGenParameterSpec.Builder("wifi",3).setBlockModes("GCM").setEncryptionPaddings("NoPadding").build());g.generateKey();
        }
        java.security.Key key=store.getKey("wifi",null);
        Cipher c=Cipher.getInstance("AES/GCM/NoPadding");
        if(encrypt){
            c.init(Cipher.ENCRYPT_MODE,key);
            return encode(c.getIV())+"."+encode(c.doFinal(value.getBytes("UTF-8")));
        }
        int i=value.indexOf('.');
        c.init(Cipher.DECRYPT_MODE,key,new GCMParameterSpec(128,Base64.decode(value.substring(0,i),0)));
        return new String(c.doFinal(Base64.decode(value.substring(i+1),0)),"UTF-8");
    }
    volatile boolean volumeShutter;
    @Override public boolean dispatchKeyEvent(KeyEvent event){
        int k=event.getKeyCode();
        if(volumeShutter&&current!=null&&current.kind.equals("remote")&&(k==KeyEvent.KEYCODE_VOLUME_UP||k==KeyEvent.KEYCODE_VOLUME_DOWN)){
            if(event.getAction()==KeyEvent.ACTION_DOWN&&event.getRepeatCount()==0)emit(current,"volume");
            return true;
        }
        return super.dispatchKeyEvent(event);
    }
    @Override protected void onPause(){
        resumed=false;
        Session session=current;
        if(session!=null&&session.usb!=null)queue.execute(session.usb::releaseQuietly);
        super.onPause();
        if(current!=null)current.controls.cancel=true;
    }
    public class Bridge {
        @JavascriptInterface public boolean usbPresent(){return UsbCamera.find(Main.this)!=null;}
        @JavascriptInterface public void joinUsb(){
            runOnUiThread(()->{
                if(isDestroyed())return;
                disconnect();
                try{
                    android.hardware.usb.UsbDevice d=UsbCamera.find(Main.this);
                    if(d==null)throw new IOException("未发现 α7 II，请使用 OTG 数据线并选择「电脑遥控」");
                    joinStart=SystemClock.elapsedRealtime();
                    Session s=new Session(null,"","remote");current=s;
                    s.usb=new UsbCamera(Main.this,s,d);s.usb.request();
                }catch(Exception e){disconnect();emit(null,"fail",e.getMessage());}
            });
        }
        @JavascriptInterface public String appearance(){return appearance.read();}
        @JavascriptInterface public void setAppearance(String name,boolean enabled,int opacity,int brightness,int blur,String palette){
            appearance.save(name,enabled,opacity,brightness,blur,palette);
            runOnUiThread(Main.this::styleWindow);
        }
        @JavascriptInterface public void pickImage(){runOnUiThread(()->appearance.pick());}
        @JavascriptInterface public void removeImage(){appearance.remove();}
        @JavascriptInterface public void firstFrame(){
            Session s=current;
            if(s!=null&&!s.firstFrame){s.firstFrame=true;timing(s.started,"first-drawn");}
        }
        @JavascriptInterface public void volume(boolean on){volumeShutter=on;}
        @JavascriptInterface public void cancelShots(){Session s=current;if(s!=null)s.controls.cancel=true;}
        @JavascriptInterface public void poll(){
            Session s=current;
            if(s==null||s.usb!=null||s.controls.polling||!s.kind.equals("remote"))return;
            s.controls.polling=true;
            queue.execute(()->{if(current==s)s.controls.poll();});
        }
        @JavascriptInterface public void landscape(boolean on){
            runOnUiThread(()->setRequestedOrientation(on?android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE:android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED));
        }
        @JavascriptInterface public void fullscreen(boolean show){
            runOnUiThread(()->{immersive=show;applyBars();});
        }
        @JavascriptInterface public void inspect(int index){
            Session s=current;
            if(s==null)return;
            s.wanted=index; s.inspectPending=index>=0;
            if(index>=0)queue.execute(()->{if(current==s&&index==s.wanted)s.inspect(index);});
        }
        @JavascriptInterface public boolean cameraWifi(){
            for(Network n:cm.getAllNetworks()){
                LinkProperties lp=cm.getLinkProperties(n);
                if(lp!=null)for(RouteInfo r:lp.getRoutes())
                    if(r.getGateway()!=null&&"192.168.122.1".equals(r.getGateway().getHostAddress()))return true;
            }
            return false;
        }
        @JavascriptInterface public String saved(){return prefs.getString("ssid","");}
        @JavascriptInterface public boolean automatic(){return prefs.getBoolean("automatic",true);}
        @JavascriptInterface public String configure(String name,String pass,boolean auto){
            if(name.isEmpty()||name.getBytes(java.nio.charset.StandardCharsets.UTF_8).length>32)
                return "请填写相机显示的完整热点名称（最多 32 字节）";
            SharedPreferences.Editor editor=prefs.edit();
            if(!pass.isEmpty()||!name.equals(saved())){
                if(!pass.matches("[ -~]{8,63}"))return "请输入 8 至 63 位热点密码，使用英文、数字或符号";
                try{editor.putString("key",secret(pass,true));}
                catch(Exception e){return "密码加密失败，请重试";}
            }
            if(!name.equals(saved()))unpair();
            editor.putString("ssid",name).putBoolean("automatic",auto).apply();
            return "";
        }
        @JavascriptInterface public void forget(){
            unpair();
            prefs.edit().remove("ssid").remove("key").remove("automatic").apply();
            password="";
        }
        @JavascriptInterface public void join(String name,String pass,String kind,boolean existing){
            runOnUiThread(()->{
                pairedNfc=tapTime!=0&&Build.VERSION.SDK_INT>=33&&!prefs.getString("ap","").isEmpty();
                joinStart=tapTime!=0?tapTime:SystemClock.elapsedRealtime();tapTime=0;
                disconnect();ssid=name;mode=kind;manual=existing;
                try{
                    password=existing?"":pass.isEmpty()&&name.equals(saved())?secret(prefs.getString("key",""),false):pass;
                    if(!existing&&(ssid.isEmpty()||password.length()<8))throw new Exception();
                }catch(Exception e){emit(null,"fail","请填写完整的热点名和密码");return;}
                List<String> need=new ArrayList<>();
                if(Build.VERSION.SDK_INT>=37)need.add("android.permission.ACCESS_LOCAL_NETWORK");
                if(!manual){
                    if(Build.VERSION.SDK_INT>=33)need.add("android.permission.NEARBY_WIFI_DEVICES");
                    else {need.add("android.permission.ACCESS_COARSE_LOCATION");need.add("android.permission.ACCESS_FINE_LOCATION");}
                }
                need.removeIf(p->checkSelfPermission(p)==0);
                if(need.isEmpty())request();else requestPermissions(need.toArray(new String[0]),1);
            });
        }
        @JavascriptInterface public void stop(boolean forget){runOnUiThread(()->{
            disconnect();if(forget){prefs.edit().clear().apply();password="";}
        });}
        // Focus shares the command executor but must not finish a shutter or dial request.
        @JavascriptInterface public void touchFocus(int point){
            Session s=current;
            if(s==null||!"remote".equals(s.kind)||point<0||point>1002000)return;
            int ticket=++s.focusTicket;
            queue.execute(()->{
                if(!s.active()||ticket!=s.focusTicket)return;
                try{if(s.usb!=null)s.usb.autofocus(ticket,point,s.controls.available.contains("setTouchAFPosition"));else s.controls.action("touch",point);}
                catch(Exception e){
                    if(ticket==s.focusTicket)emit(s,"note","触摸对焦失败 · "+e.getMessage());
                }
            });
        }
        @JavascriptInterface public void action(String key,int index){
            Session s=current;
            if(s!=null){
                if(key.startsWith("series/"))s.controls.cancel=false;
                queue.execute(()->{if(current==s)s.action(key,index);});
            }
        }
    }
    public void onRequestPermissionsResult(int code,String[] names,int[] results){
        super.onRequestPermissionsResult(code,names,results);
        for(int r:results)if(r!=0){emit(null,"fail","请在系统设置中允许附近设备和本地网络访问");return;}
        if(results.length>0)request();
    }
    void pair(){
        final int token=attempt;
        pairing=true;
        emit(null,"status","正在查找相机，首次使用请确认配对");
        String pattern=java.util.regex.Pattern.quote(ssid);
        boolean sony=Build.VERSION.SDK_INT>=34&&ssid.matches("DIRECT-[a-zA-Z0-9]{4}:ILCE-7M2");
        if(sony)pattern="DIRECT-"+ssid.substring(7,11).replaceAll("[0O]","[0O]")+":ILCE-7M2";
        WifiDeviceFilter filter=new WifiDeviceFilter.Builder()
            .setNamePattern(java.util.regex.Pattern.compile("^"+pattern+"$")).build();
        AssociationRequest req=new AssociationRequest.Builder().addDeviceFilter(filter).setSingleDevice(!sony).build();
        companions().associate(req,getMainExecutor(),new CompanionDeviceManager.Callback(){
            public void onAssociationPending(IntentSender sender){
                if(token!=attempt||isDestroyed())return;
                try{startIntentSenderForResult(sender,81,null,0,0,0);}
                catch(Exception e){onFailure(e.getMessage());}
            }
            public void onFailure(CharSequence reason){
                if(token!=attempt||!pairing)return;
                pairing=false;
                emit(null,"fail","未完成配对，请检查相机热点名称、Wi-Fi 和定位开关");
            }
        });
    }
    protected void onActivityResult(int code,int result,Intent data){
        super.onActivityResult(code,result,data);
        if(code==Appearance.PICK){
            appearance.importImage(result==RESULT_OK&&data!=null?data.getData():null);
            return;
        }
        if(code!=81||!pairing)return;
        pairing=false;
        if(result==RESULT_OK&&data!=null&&Build.VERSION.SDK_INT>=33){
            AssociationInfo info=data.getParcelableExtra(CompanionDeviceManager.EXTRA_ASSOCIATION,AssociationInfo.class);
            if(info!=null&&info.getDeviceMacAddress()!=null){
                if(Build.VERSION.SDK_INT>=34&&info.getAssociatedDevice()!=null){
                    android.net.wifi.ScanResult resultWifi=info.getAssociatedDevice().getWifiDevice();
                    if(resultWifi!=null&&resultWifi.SSID!=null&&!resultWifi.SSID.isEmpty())ssid=resultWifi.SSID;
                }
                prefs.edit().putString("ssid",ssid).putString("ap",info.getDeviceMacAddress().toString()).apply();
                request();return;
            }
        }
        emit(null,"fail","未完成配对，请检查热点名称和相机模式");
    }
    void request(){request(true);}
    void wifiFailed(ConnectivityManager.NetworkCallback source,String reason){
        if(callback!=source||retryTask!=null)return;
        timing(joinStart,reason);
        boolean connecting=current==null;
        boolean enabled=getSystemService(WifiManager.class).isWifiEnabled();
        int delay=connecting&&pairedNfc&&enabled?hotspot.nextDelay(SystemClock.elapsedRealtime()):-1;
        if(delay<0){
            disconnect();
            emit(null,"fail",!enabled?"请开启 Wi-Fi 后重试":connecting?
                "未能连接相机热点，请确认相机已开启热点后点选设备重试":"与相机的 Wi-Fi 连接已断开");
            return;
        }
        // Keep the callback identity reserved until retry or cancellation, including during cold start.
        emit(null,"status","等待相机热点，正在重试（"+hotspot.count()+"/2）");
        retryAt=SystemClock.elapsedRealtime()+delay;
        retryTask=()->{
            if(callback!=source||current!=null||isDestroyed()||!resumed)return;
            wifiHandler.removeCallbacks(retryTask);
            retryTask=null;
            callback=null;
            try{cm.unregisterNetworkCallback(source);}catch(RuntimeException ignored){}
            timing(joinStart,"retry-"+hotspot.count());
            request(false);
        };
        wifiHandler.postDelayed(retryTask,delay);
    }
    void request(boolean preferChannel){
        try{
            if(manual){
                for(Network n:cm.getAllNetworks()){
                    NetworkCapabilities c=cm.getNetworkCapabilities(n);
                    if(c!=null&&c.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)){ LinkProperties lp=cm.getLinkProperties(n);if(lp!=null)for(RouteInfo r:lp.getRoutes())if(r.getGateway()!=null&&"192.168.122.1".equals(r.getGateway().getHostAddress())){start(n);return;} }
                }
                throw new Exception("未找到 A7 II 热点，请在系统 Wi-Fi 中连接相机");
            }
            WifiNetworkSpecifier.Builder builder=new WifiNetworkSpecifier.Builder().setSsid(ssid).setWpa2Passphrase(password);
            if(Build.VERSION.SDK_INT>=33&&companions()!=null){
                String mac=prefs.getString("ap","");
                if(mac.isEmpty()||companions().getMyAssociations().stream().noneMatch(a->MacAddress.fromString(mac).equals(a.getDeviceMacAddress()))){pair();return;}
                builder.setBssid(MacAddress.fromString(mac));
            }
            boolean preferred=false;
            int mhz=prefs.getInt("channelMHz",0);
            if(pairedNfc&&preferChannel&&Build.VERSION.SDK_INT>=34&&mhz>0){
                try{
                    if(getSystemService(WifiManager.class).getMaxNumberOfChannelsPerNetworkSpecifierRequest()>0){
                        builder.setPreferredChannelsFrequenciesMhz(new int[]{mhz});
                        preferred=true;
                    }
                }catch(RuntimeException ignored){}
            }
            emit(null,"status",preferChannel?"正在连接相机热点…":"正在全频段查找相机热点…");
            WifiNetworkSpecifier spec=builder.build();
            NetworkRequest req=new NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET).setNetworkSpecifier(spec).build();
            long now=SystemClock.elapsedRealtime();
            if(preferChannel)hotspot.begin(now);
            int timeout=hotspot.remaining(now);
            if(timeout==0){disconnect();emit(null,"fail","连接超时，请点选设备重试");return;}
            callback=new ConnectivityManager.NetworkCallback(){
                public void onAvailable(Network n){runOnUiThread(()->{if(callback==this&&current==null&&retryTask==null)start(n);});}
                public void onUnavailable(){runOnUiThread(()->wifiFailed(this,"unavailable"));}
                public void onLost(Network n){runOnUiThread(()->wifiFailed(this,"lost"));}
            };
            timing(joinStart,preferred?"request-preferred":"request");
            cm.requestNetwork(req,callback,timeout);
            // The first scan can run before the camera has switched on its hotspot.
            if(pairedNfc&&preferChannel){
                ConnectivityManager.NetworkCallback first=callback;
                wifiHandler.postDelayed(()->{
                    if(callback!=first||current!=null||retryTask!=null||isDestroyed()||!resumed)return;
                    callback=null;
                    try{cm.unregisterNetworkCallback(first);}catch(RuntimeException ignored){}
                    request(false);
                },4200);
            }
        }catch(Exception e){disconnect();emit(null,"fail",e.getMessage());}
    }
    void start(Network n){
        timing(joinStart,"wifi");
        String host="192.168.122.1";
        LinkProperties lp=cm.getLinkProperties(n);
        if(lp!=null)for(RouteInfo r:lp.getRoutes())if(r.isDefaultRoute()&&r.getGateway() instanceof Inet4Address)host=r.getGateway().getHostAddress();
        Session s=new Session(n,host,mode);current=s;
        emit(s,"status","已接入 Wi-Fi，正在与相机握手");
        queue.execute(()->{
            try{
                s.open();
                runOnUiThread(()->{
                    if(current!=s)return;
                    if(!s.remoteShown){
                        emit(s,"ready",s.album==null?s.items.size():s.album.photos.size(),s.kind);
                    }
                    if(!manual&&Build.VERSION.SDK_INT>=34){
                        NetworkCapabilities caps=cm.getNetworkCapabilities(n);
                        if(caps!=null&&caps.getTransportInfo() instanceof WifiInfo){
                            int f=((WifiInfo)caps.getTransportInfo()).getFrequency();
                            if(f>0)prefs.edit().putInt("channelMHz",f).apply();
                        }
                    }
                });
            }catch(Exception e){runOnUiThread(()->{if(current==s){disconnect();emit(null,"fail","请核对相机模式 · "+e.getMessage());}});}
        });
    }
    void disconnect(){
        attempt++;pairing=false;volumeShutter=false;
        wifiHandler.removeCallbacksAndMessages(null);retryTask=null;
        Session s=current;current=null;
        if(s!=null&&s.usb!=null)s.usb.close();
        if(s!=null){s.ptp.close();if(s.stream!=null)new Thread(()->s.stream.disconnect()).start();}
        if(callback!=null)try{cm.unregisterNetworkCallback(callback);}catch(Exception ignored){}
        callback=null;
    }
    protected void onDestroy(){disconnect();queue.shutdownNow();web.destroy();super.onDestroy();}
    class Session {
        UsbCamera usb;
        final long started=joinStart;
        boolean remoteShown;
        volatile boolean firstFrame;
        volatile int focusTicket;
        final Network net;
        final String host;
        String kind;
        Album album;
        final Ptp ptp=new Ptp();
        List<Integer> items=new ArrayList<>();
        volatile HttpURLConnection stream;
        final CameraControls controls=new CameraControls(this);
        volatile int previewId;
        boolean active(){return current==this;}
        void later(Runnable task){
            if(!active())return;
            try{queue.execute(()->{if(active())task.run();});}
            catch(RejectedExecutionException ignored){}
        }
        void message(String k,Object...args){emit(this,k,args);}
        int seq;
        Session(Network n,String h,String k){net=n;host=h;kind=k;}
        HttpURLConnection http(String url)throws Exception{
            if(current!=this)throw new IOException("已断开");
            URL u=new URL(url);
            if(!u.getHost().equals(host)||!"http".equals(u.getProtocol()))throw new IOException("相机地址不匹配");
            HttpURLConnection c=(HttpURLConnection)net.openConnection(u);
            c.setInstanceFollowRedirects(false);c.setConnectTimeout(4000);c.setReadTimeout(30000);return c;
        }
        JSONArray rpc(String method,Object...params)throws Exception{return versioned(method,"1.0",params);}
        JSONArray versioned(String method,String version,Object...params)throws Exception{
            HttpURLConnection c=http("http://"+host+":8080/sony/camera");
            if(method.equals("getEvent"))c.setReadTimeout(3500);
            if(method.equals("actTakePicture")||method.equals("awaitTakePicture"))c.setReadTimeout(125000);
            c.setDoOutput(true);c.setRequestProperty("Content-Type","application/json");
            JSONObject obj=new JSONObject().put("method",method).put("params",new JSONArray(Arrays.asList(params))).put("id",++seq).put("version",version);
            try{
                try(OutputStream out=c.getOutputStream()){out.write(obj.toString().getBytes("UTF-8"));}
                ByteArrayOutputStream bytes=new ByteArrayOutputStream();
                try(InputStream input=c.getInputStream()){copy(input,bytes,1048576);}
                JSONObject reply=new JSONObject(bytes.toString("UTF-8"));
                if(reply.has("error"))throw new IOException(method+" "+reply.get("error"));
                return reply.getJSONArray(reply.has("result")?"result":"results");
            }finally{c.disconnect();}
        }
        void open()throws Exception{
            if(kind.equals("remote")){
                try{remote();return;}
                catch(IOException e){if(seq>1)throw e;kind="card";}
            }
            if(kind.equals("card")){
                try{
                    album=new Album(this::http,host);
                    album.browse("PhotoRoot",0);
                    return;
                }catch(ConnectException e){album=null;}
                String guid=prefs.getString("guid",UUID.randomUUID().toString());
                prefs.edit().putString("guid",guid).apply();
                ptp.open(net.getSocketFactory(),host,UUID.fromString(guid));items=ptp.list();return;
            }
        }
        void remote()throws Exception{
            controls.readList(rpc("getAvailableApiList").getJSONArray(0));
            timing(started,"api");
            if(controls.available.contains("startRecMode")){
                rpc("startRecMode");
                controls.readList(rpc("getAvailableApiList").getJSONArray(0));
            }
            boolean requested=false;
            for(int i=0;i<=25;i++){
                if(!requested&&controls.available.contains("startLiveview")){
                    requested=true;
                    showRemote();
                    preview();
                }
                if(i==25||controls.available.contains("actTakePicture")||controls.available.contains("startMovieRec")||controls.available.contains("stopMovieRec"))break;
                Thread.sleep(i<3?120:350);
                controls.readList(rpc("getAvailableApiList").getJSONArray(0));
            }
            showRemote();
            controls.warmUp();
        }
        void showRemote(){
            if(remoteShown)return;
            remoteShown=true;
            emit(this,"ready",0,"remote",true);
        }
        void pausePreview()throws Exception{
            ++previewId;
            HttpURLConnection old=stream;stream=null;
            if(old!=null)new Thread(old::disconnect).start();
            emit(this,"live",false,"paused");
            if(controls.available.contains("stopLiveview"))rpc("stopLiveview");
        }
        void preview(){
            final int id=++previewId;
            emit(this,"previewStarting");
            try{
                String url=rpc("startLiveview").getString(0);
                new Thread(()->{
                    HttpURLConnection connection=null;
                    try{
                        if(id!=previewId||!active())return;
                        connection=http(url);connection.setReadTimeout(12000);stream=connection;
                        try(InputStream in=new BufferedInputStream(connection.getInputStream(),65536)){
                            long last=0;
                            while(active()&&previewId==id){
                                byte[] jpeg=Live.frame(in);
                                long now=SystemClock.elapsedRealtime();
                                if(jpeg!=null&&now-last>=80&&pageReady&&webVisible()&&previewId==id){
                                    last=now;emit(this,"frame",encode(jpeg));
                                }
                            }
                        }
                    }catch(Exception e){
                        if(active()&&id==previewId)emit(this,"live",false);
                    }finally{if(connection!=null)connection.disconnect();}
                }).start();
            }catch(Exception e){emit(this,"live",false);}
        }
        boolean webVisible(){return !isFinishing()&&!isDestroyed()&&hasWindowFocus();}
        final String base="https://preview.invalid/"+UUID.randomUUID()+"/";
        final android.util.LruCache<String,byte[]> previews=new android.util.LruCache<String,byte[]>(12*1024*1024){
            @Override protected int sizeOf(String k,byte[] data){return data.length;}
        };
        volatile int wanted=-1; volatile boolean inspectPending;
        void inspect(int i){
            try{
                String url=base+i;
                if(previews.get(url)!=null){emit(this,"detail",i,url);return;}
                byte[] data;
                if(album!=null){
                    Album.Photo p=album.photos.get(i);
                    data=Album.read(http(p.large.isEmpty()?p.url:p.large),33554432);
                }else{
                    ByteArrayOutputStream bytes=new ByteArrayOutputStream();
                    ptp.call(0x1009,bytes,items.get(i));data=bytes.toByteArray();
                }
                if(wanted!=i)return;
                android.graphics.BitmapFactory.Options opt=new android.graphics.BitmapFactory.Options();
                opt.inJustDecodeBounds=true;
                android.graphics.BitmapFactory.decodeByteArray(data,0,data.length,opt);
                if(opt.outWidth<=0)throw new IOException("预览图不可用");
                if(Math.max(opt.outWidth,opt.outHeight)>3000||data.length>3000000){
                    opt.inJustDecodeBounds=false;opt.inSampleSize=1;
                    while(Math.max(opt.outWidth,opt.outHeight)/opt.inSampleSize>3000)opt.inSampleSize*=2;
                    android.graphics.Bitmap bitmap=android.graphics.BitmapFactory.decodeByteArray(data,0,data.length,opt);
                    ByteArrayOutputStream compressed=new ByteArrayOutputStream();
                    bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG,90,compressed);
                    bitmap.recycle();data=compressed.toByteArray();
                }
                previews.put(url,data);
                if(wanted==i)emit(this,"detail",i,url);
            }catch(Exception e){if(wanted==i)emit(this,"detail",i,"");}finally{if(wanted==i)inspectPending=false;}
        }
        void action(String key,int i){
            try{
                if(usb!=null){
                    if(key.equals("refresh"))usb.refresh();
                    else if(key.equals("focus"))usb.half(true);
                    else if(key.equals("release"))usb.half(false);
                    else if(key.equals("detectRange"))usb.detectRange();
                    else if(key.equals("ev"))usb.adjust("EV",i);
                    else if(key.startsWith("option/"))usb.adjust(key.substring(7),i);
                    else if(key.equals("pause")){usb.streaming=false;emit(this,"live",false,"paused");}
                    else if(key.equals("resume")){
                        try{usb.startView();}catch(Exception e){emit(this,"live",false);throw e;}
                    }
                    else if(key.startsWith("series/"))controls.action(key,i);
                    else throw new IOException("USB 模式不支持此操作");
                }else if(key.equals("ev")){
                    rpc("setExposureCompensation",i);emit(this,"ev",rpc("getAvailableExposureCompensation"));
                }else if(key.equals("timer")){
                    rpc("setSelfTimer",i);emit(this,"timer",rpc("getAvailableSelfTimer"));
                }else if(key.equals("focus"))rpc("actHalfPressShutter");
                else if(key.equals("release"))rpc("cancelHalfPressShutter");
                else if(kind.equals("remote"))controls.action(key,i);
                else if(key.equals("page")&&album!=null){
                    int end=Math.min(i+12,album.photos.size());
                    for(int j=i;j<end&&current==this;j++){
                        if(j>i&&inspectPending){end=j;break;}
                        Album.Photo p=album.photos.get(j);
                        String preview="";
                        if(!p.thumb.isEmpty())try{preview=encode(Album.read(http(p.thumb),524288));}catch(IOException ignored){}
                        emit(this,"item",j,p.title,preview,p.date);
                    }
                    emit(this,"page",end);
                }else if(key.equals("save")&&album!=null){
                    Album.Photo p=album.photos.get(i);save(p.title,p.url,0);
                }else if(key.equals("page")){
                    for(int j=i;j<Math.min(items.size(),i+12)&&current==this;j++){
                        int h=items.get(j);
                        String name=ptp.name(h);
                        if(!name.matches("(?i).+\\.jpe?g"))continue;
                        String thumb="";
                        try{thumb=encode(ptp.call(0x100a,null,h).array());}
                        catch(IOException e){if(!String.valueOf(e.getMessage()).startsWith("PTP 2"))throw e;}
                        emit(this,"item",j,name,thumb);
                    }
                    emit(this,"page",Math.min(items.size(),i+12));
                }else if(key.equals("save")){
                    int h=items.get(i);save(ptp.name(h),null,h);
                }
            }catch(Exception e){emit(this,"note","操作失败 · "+e.getMessage());}
            finally{emit(this,"done");}
        }
        void save(String name,String url,int handle)throws Exception{
            save(name,url,handle,0);
        }
        void save(String name,String url,int handle,int expected)throws Exception{
            boolean raw=name.endsWith(".arw");
            File staged=null;
            if(expected>0){
                staged=new File(getFilesDir(),name);
                try(FileOutputStream file=new FileOutputStream(staged);BufferedOutputStream data=new BufferedOutputStream(file,131072)){
                    usb.ptp.transact(0x1009,null,data,expected,handle);
                    data.flush();file.getFD().sync();
                }
                if(staged.length()!=expected)throw new IOException("USB 回传不完整，已保留接收数据");
            }
            ContentResolver cr=getContentResolver();ContentValues v=new ContentValues();
            v.put("_display_name",name);v.put("mime_type",raw?"image/x-sony-arw":"image/jpeg");v.put("relative_path","Pictures/FocusLink");v.put("is_pending",1);
            Uri uri=cr.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI,v);
            if(uri==null)throw new IOException("无法写入相册");
            try{
                try(OutputStream out=new BufferedOutputStream(cr.openOutputStream(uri))){
                    if(staged!=null){try(InputStream input=new FileInputStream(staged)){copy(input,out,134217728);}}
                    else if(url==null)ptp.call(0x1009,out,handle);
                    else{
                        HttpURLConnection c=http(url);
                        try(InputStream input=c.getInputStream()){copy(input,out,134217728);}
                        finally{c.disconnect();}
                    }
                }
                android.graphics.BitmapFactory.Options o=new android.graphics.BitmapFactory.Options();o.inJustDecodeBounds=true;
                try(InputStream check=cr.openInputStream(uri)){android.graphics.BitmapFactory.decodeStream(check,null,o);}
                if(!raw&&o.outWidth<=0)throw new IOException("未收到有效照片");
                if(staged!=null)try(ParcelFileDescriptor f=cr.openFileDescriptor(uri,"r")){
                    if(f==null||f.getStatSize()!=expected)throw new IOException("相册写入不完整");
                }
                v.clear();v.put("is_pending",0);if(cr.update(uri,v,null,null)==0)throw new IOException("发布失败");
                if(staged!=null)staged.delete();
                if(raw)return;
                if(kind.equals("card"))emit(this,"saved",name);
                else {
                    String key=base+"shot-"+System.nanoTime();
                    try{
                        o.inJustDecodeBounds=false;o.inSampleSize=1;
                        while(Math.max(o.outWidth,o.outHeight)/o.inSampleSize>1600)o.inSampleSize*=2;
                        android.graphics.Bitmap b;
                        try(InputStream file=cr.openInputStream(uri)){b=android.graphics.BitmapFactory.decodeStream(file,null,o);}
                        ByteArrayOutputStream out=new ByteArrayOutputStream();
                        b.compress(android.graphics.Bitmap.CompressFormat.JPEG,88,out);b.recycle();
                        previews.put(key,out.toByteArray());emit(this,"shot",key,name);
                    }catch(Exception ignored){}
                }
            }catch(Exception e){cr.delete(uri,null,null);throw e;}
        }
        void copy(InputStream in,OutputStream out,int max)throws IOException{
            byte[] buf=new byte[32768];int n;
            while((n=in.read(buf))!=-1){if((max-=n)<0)throw new IOException("数据过大");out.write(buf,0,n);}
        }
    }
}



