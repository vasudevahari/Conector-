package app.orbit.link;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.hardware.Camera;
import android.os.Bundle;
import android.view.*;
import android.widget.*;
import com.google.zxing.*;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.qrcode.QRCodeReader;

@SuppressWarnings("deprecation")
public class Scanner extends Activity implements SurfaceHolder.Callback {
    Camera cam;
    SurfaceView surface;
    boolean active;
    long previous;
    static String decode(LuminanceSource source) {
        try { return new QRCodeReader().decode(new BinaryBitmap(new HybridBinarizer(source))).getText(); }
        catch(Exception e){return null;}
    }
    public void onCreate(Bundle b){
        super.onCreate(b);
        FrameLayout box=new FrameLayout(this);
        box.setBackgroundColor(0xff181828);
        surface=new SurfaceView(this);
        box.addView(surface);
        TextView label=new TextView(this);
        label.setText("Scan the Orbit code on your Mac");
        label.setTextSize(17);label.setTextColor(Color.WHITE);label.setGravity(Gravity.CENTER);
        label.setBackgroundColor(0xce19192b);label.setPadding(16,55,16,95);
        box.addView(label,new FrameLayout.LayoutParams(-1,-2,Gravity.BOTTOM));
        setContentView(box);
        surface.getHolder().addCallback(this);
    }
    protected void onResume(){super.onResume();active=true;open();}
    protected void onPause(){active=false;release();super.onPause();}
    void release(){if(cam!=null){cam.setPreviewCallback(null);cam.stopPreview();cam.release();cam=null;}}
    public void surfaceCreated(SurfaceHolder h){open();}
    public void surfaceDestroyed(SurfaceHolder h){release();}
    public void surfaceChanged(SurfaceHolder h,int f,int w,int y){}
    void open(){
        if(cam!=null||!active||!surface.getHolder().getSurface().isValid())return;
        try {
            cam=Camera.open();
            Camera.Parameters p=cam.getParameters();
            if(p.getSupportedFocusModes().contains("continuous-picture"))p.setFocusMode("continuous-picture");
            Camera.Size best=p.getPreviewSize();
            for(Camera.Size s:p.getSupportedPreviewSizes())if(Math.abs(s.width-1280)<Math.abs(best.width-1280))best=s;
            p.setPreviewSize(best.width,best.height);
            cam.setParameters(p);
            Camera.CameraInfo info=new Camera.CameraInfo();Camera.getCameraInfo(0,info);
            cam.setDisplayOrientation(info.orientation);
            float ratio=(float)best.height/best.width;
            int w=getResources().getDisplayMetrics().widthPixels,h=getResources().getDisplayMetrics().heightPixels;
            int previewW=Math.min(w,Math.round(h*ratio));
            surface.setLayoutParams(new FrameLayout.LayoutParams(previewW,Math.round(previewW/ratio),Gravity.CENTER));
            cam.setPreviewDisplay(surface.getHolder());
            cam.setPreviewCallback((data,c)->{
                if(!active||System.currentTimeMillis()-previous<220)return;
                previous=System.currentTimeMillis();
                Camera.Size s=c.getParameters().getPreviewSize();
                String value=decode(new PlanarYUVLuminanceSource(data,s.width,s.height,0,0,s.width,s.height,false));
                if(value!=null){active=false;setResult(RESULT_OK,new Intent().putExtra("qr",value));finish();}
            });
            cam.startPreview();
        } catch(Exception e){Toast.makeText(this,"Camera unavailable. Try a QR image.",Toast.LENGTH_LONG).show();finish();}
    }
}
