package cn.focuslink.camera;

import android.graphics.*;
import android.view.*;
import android.widget.*;
import java.util.function.Consumer;

/** The white rectangle represents the entire edge-to-edge background. */
final class WallpaperCrop extends View {
    private final Bitmap image;
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
    private final RectF box=new RectF(), photo=new RectF();
    private float scale,minScale,x,y,prevX,prevY,span;
    private final float dp;

    static void show(Main a,Bitmap image,Consumer<Rect> done){
        LinearLayout layer=new LinearLayout(a);
        layer.setOrientation(LinearLayout.VERTICAL);
        layer.setBackgroundColor(0xff101114);
        layer.setClickable(true);
        a.frame.addView(layer,-1,-1);
        a.cropLayer=layer;
        a.styleWindow();
        layer.setPadding(0,a.topInset,0,0);
        layer.requestApplyInsets();
        WallpaperCrop crop=new WallpaperCrop(a,image);
        LinearLayout bar=new LinearLayout(a);
        bar.setGravity(Gravity.CENTER);
        layer.addView(bar,-1,-2);
        String[] labels={"取消","重置","使用图片"};
        for(int i=0;i<3;i++){
            Button b=new Button(a);
            b.setText(labels[i]);b.setTextColor(i==2?0xffffaa78:Color.WHITE);
            b.setBackgroundColor(Color.TRANSPARENT);
            bar.addView(b,new LinearLayout.LayoutParams(0,-2,1));
            final int action=i;
            b.setOnClickListener(v->{
                if(action==1){crop.reset();return;}
                if(action==2&&crop.box.isEmpty())return;
                a.frame.removeView(layer);a.cropLayer=null;a.cancelCrop=null;
                a.styleWindow();
                done.accept(action==2?crop.selection():null);
            });
            if(i==0)a.cancelCrop=()->b.performClick();
        }
        layer.addView(crop,new LinearLayout.LayoutParams(-1,0,1));
        TextView hint=new TextView(a);
        hint.setGravity(Gravity.CENTER);hint.setTextColor(0xffdedee3);
        hint.setText("拖动调整位置 · 双指缩放");
        layer.addView(hint,-1,(int)(46*crop.dp));
    }
    WallpaperCrop(Main a,Bitmap image){
        super(a);this.image=image;dp=getResources().getDisplayMetrics().density;
    }
    @Override protected void onSizeChanged(int w,int h,int oldW,int oldH){
        View screen=(View)getParent();
        float ratio=(float)screen.getWidth()/Math.max(1,screen.getHeight());
        float width=Math.min(w-32*dp,(h-20*dp)*ratio),height=width/ratio;
        box.set((w-width)/2,(h-height)/2,(w+width)/2,(h+height)/2);
        reset();
    }
    void reset(){
        minScale=scale=Math.max(box.width()/image.getWidth(),box.height()/image.getHeight());
        x=box.centerX()-image.getWidth()*scale/2;y=box.centerY()-image.getHeight()*scale/2;
        invalidate();
    }
    Rect selection(){
        int w=image.getWidth(),h=image.getHeight();
        int left=Math.max(0,Math.min(w-1,Math.round((box.left-x)/scale)));
        int top=Math.max(0,Math.min(h-1,Math.round((box.top-y)/scale)));
        return new Rect(left,top,Math.max(left+1,Math.min(w,Math.round((box.right-x)/scale))),
            Math.max(top+1,Math.min(h,Math.round((box.bottom-y)/scale))));
    }
    @Override protected void onDraw(Canvas c){
        photo.set(x,y,x+image.getWidth()*scale,y+image.getHeight()*scale);
        paint.setColor(Color.WHITE);c.drawBitmap(image,null,photo,paint);
        c.save();c.clipOutRect(box);c.drawColor(0xb8000000);c.restore();
        paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(dp);c.drawRect(box,paint);
        paint.setColor(0x80ffffff);paint.setStrokeWidth(dp/2);
        for(int i=1;i<=2;i++){
            float dx=box.left+box.width()*i/3,dy=box.top+box.height()*i/3;
            c.drawLine(dx,box.top,dx,box.bottom,paint);c.drawLine(box.left,dy,box.right,dy,paint);
        }
    }
    @Override public boolean onTouchEvent(MotionEvent e){
        int action=e.getActionMasked();
        if(action==MotionEvent.ACTION_UP||action==MotionEvent.ACTION_CANCEL)return true;
        int skip=action==MotionEvent.ACTION_POINTER_UP?e.getActionIndex():-1;
        int a=skip==0?1:0,b=skip==1||skip==0?2:1;
        float cx=e.getX(a),cy=e.getY(a),distance=0;
        if(b<e.getPointerCount()){
            distance=(float)Math.hypot(cx-e.getX(b),cy-e.getY(b));
            cx=(cx+e.getX(b))/2;cy=(cy+e.getY(b))/2;
        }
        if(action==MotionEvent.ACTION_MOVE&&scale>0){
            float next=span>0&&distance>0?Math.max(minScale,Math.min(minScale*8,scale*distance/span)):scale;
            x=Math.min(box.left,Math.max(box.right-image.getWidth()*next,cx-(prevX-x)*next/scale));
            y=Math.min(box.top,Math.max(box.bottom-image.getHeight()*next,cy-(prevY-y)*next/scale));
            scale=next;invalidate();
        }
        prevX=cx;prevY=cy;span=distance;return true;
    }
}
