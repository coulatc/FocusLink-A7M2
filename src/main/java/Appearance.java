package cn.focuslink.camera;

import android.content.*;
import android.graphics.*;
import android.net.Uri;
import android.util.AtomicFile;
import android.webkit.WebResourceResponse;
import java.io.*;
import java.util.*;
import org.json.JSONObject;

final class Appearance {
    static final int PICK=82;
    private final Main activity;
    private final SharedPreferences prefs;
    private final AtomicFile wallpaper;
    Appearance(Main activity){
        this.activity=activity;
        prefs=activity.getSharedPreferences("appearance",0);
        wallpaper=new AtomicFile(new File(activity.getFilesDir(),"background.jpg"));
    }
    String name(){return prefs.getString("theme","dark");}
    boolean followsSystem(){return name().equals("md")&&"system".equals(prefs.getString("palette","purple"));}
    private boolean night(){return (activity.getResources().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK)==android.content.res.Configuration.UI_MODE_NIGHT_YES;}
    boolean light(){return name().equals("light")||(name().equals("md")&&!(followsSystem()&&night()));}
    private String hex(int id){return String.format(Locale.ROOT,"#%06x",activity.getColor(id)&0xffffff);}
    private int surface(boolean dark){
        if(android.os.Build.VERSION.SDK_INT<31)return dark?0xff141218:0xfff9f8ff;
        return activity.getColor(dark?android.R.color.system_neutral1_900:android.R.color.system_neutral1_10);
    }
    private Map<String,Object> systemColors(){
        boolean dark=night();
        Map<String,Object> colors=new HashMap<>();
        colors.put("dark",dark);
        colors.put("bg",String.format(Locale.ROOT,"#%06x",surface(dark)&0xffffff));
        if(android.os.Build.VERSION.SDK_INT>=31){
            colors.put("accent",hex(dark?android.R.color.system_accent1_200:android.R.color.system_accent1_600));
            colors.put("onaccent",hex(dark?android.R.color.system_accent1_800:android.R.color.system_accent1_0));
            colors.put("tint",hex(dark?android.R.color.system_accent1_700:android.R.color.system_accent1_100));
            colors.put("ink",hex(dark?android.R.color.system_neutral1_100:android.R.color.system_neutral1_900));
            colors.put("muted",hex(dark?android.R.color.system_neutral2_200:android.R.color.system_neutral2_600));
        }
        return colors;
    }
    int background(){
        switch(name()){
            case "oled":return Color.BLACK;
            case "light":return 0xfff5f6f8;
            case "md":return followsSystem()?surface(night()):0xfff9f8ff;
            default:return 0xff111315;
        }
    }
    String read(){
        Map<String,Object> values=new HashMap<>(prefs.getAll());
        values.put("system",systemColors());
        if(!wallpaper.getBaseFile().isFile())values.remove("image");
        return new JSONObject(values).toString();
    }
    void save(String name,boolean enabled,int opacity,int brightness,int blur,String palette){
        if(!Arrays.asList("dark","light","oled","md").contains(name))return;
        SharedPreferences.Editor edit=prefs.edit();
        if(palette.matches("#[a-fA-F0-9]{6}"))edit.putString("custom",palette);
        edit.putString("theme",name).putString("palette",palette).putBoolean("wall",enabled)
            .putInt("opacity",Math.min(100,Math.max(0,opacity)))
            .putInt("brightness",Math.min(160,Math.max(20,brightness)))
            .putInt("blur",Math.min(24,Math.max(0,blur))).apply();
    }
    void pick(){
        Intent intent=new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*");
        try{activity.startActivityForResult(intent,PICK);}
        catch(ActivityNotFoundException e){activity.emit(null,"wallpaper","","无法打开系统图片选择器");}
    }
    void importImage(Uri uri){
        if(uri==null){activity.emit(null,"wallpaper","","");return;}
        new Thread(()->{
            try{
                if(!"content".equals(uri.getScheme()))throw new IOException();
                ImageDecoder.Source source=ImageDecoder.createSource(activity.getContentResolver(),uri);
                Bitmap sourceImage=ImageDecoder.decodeBitmap(source,(decoder,info,src)->{
                    int w=info.getSize().getWidth(),h=info.getSize().getHeight();
                    float scale=Math.min(1f,2400f/Math.max(w,h));
                    decoder.setTargetSize(Math.max(1,Math.round(w*scale)),Math.max(1,Math.round(h*scale)));
                    decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                });
                activity.runOnUiThread(()->{
                    if(activity.isDestroyed()||activity.isFinishing())return;
                    WallpaperCrop.show(activity,sourceImage,rect->{
                        if(rect==null){activity.emit(null,"wallpaper","","");return;}
                        saveCrop(sourceImage,rect);
                    });
                });
            }catch(Exception | OutOfMemoryError e){
                activity.emit(null,"wallpaper","","图片读取失败，请尝试其他图片");
            }
        },"BackgroundImport").start();
    }
    private void saveCrop(Bitmap source,Rect rect){
        new Thread(()->{
            Bitmap bitmap=null;
            try{
                bitmap=Bitmap.createBitmap(source,rect.left,rect.top,rect.width(),rect.height());
                String id=UUID.randomUUID().toString();
                synchronized(wallpaper){
                    FileOutputStream out=wallpaper.startWrite();
                    try{
                        if(!bitmap.compress(Bitmap.CompressFormat.JPEG,91,out))throw new IOException();
                        wallpaper.finishWrite(out);
                    }catch(Exception e){wallpaper.failWrite(out);throw e;}
                    prefs.edit().putString("image",id).putBoolean("wall",true).apply();
                }
                activity.emit(null,"wallpaper",id,"");
            }catch(Exception | OutOfMemoryError e){
                activity.emit(null,"wallpaper","","图片读取失败，请尝试其他图片");
            }finally{if(bitmap!=null&&bitmap!=source)bitmap.recycle();}
        },"BackgroundSave").start();
    }
    WebResourceResponse image(){
        synchronized(wallpaper){
            try{
                return new WebResourceResponse("image/jpeg",null,200,"OK",
                    Collections.singletonMap("Cache-Control","no-store"),wallpaper.openRead());
            }catch(IOException e){
                return new WebResourceResponse("image/jpeg",null,404,"Missing",null,null);
            }
        }
    }
    void remove(){
        synchronized(wallpaper){
            wallpaper.delete();
            prefs.edit().remove("image").putBoolean("wall",false).apply();
        }
    }
}
