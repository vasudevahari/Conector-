package app.orbit.link;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.media.*;
import android.media.projection.MediaProjectionManager;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.text.InputFilter;
import android.view.*;
import android.widget.*;
import com.google.zxing.RGBLuminanceSource;
import org.json.*;
import java.io.*;
import java.util.Locale;
import static app.orbit.link.Peer.packet;

public class Main extends Activity {
    static Main current;
    static final int SCAN=1,IMAGE=2,FILE=3,SAVE=4,SCREEN=5,CAMERA=6,POST=7;
    final int ink=0xff1b192d,sub=0xff66647d,purple=0xff6744e9,lite=0xffede9ff;
    Peer peer;
    Sync sync;
    public void onWindowFocusChanged(boolean focused){
        super.onWindowFocusChanged(focused);
        if(focused&&sync!=null)sync.check();
    }
    Transfer transfer;
    LinearLayout root;
    ScrollView scroll;
    TextView fileStatus,inbox,alertState,videoState;
    Button stopButton,screenButton,cameraButton,alertButton;
    AlertDialog approval;
    boolean shareAlerts,video,camera,resumed;
    Intent projection;
    Ringtone ringing;
    final Handler main=new Handler(Looper.getMainLooper());

    protected void onCreate(Bundle state){
        super.onCreate(state);
        current=this;
        scroll=new ScrollView(this);
        root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(root);
        scroll.setOnApplyWindowInsetsListener((v,i)->{
            v.setPadding(i.getSystemWindowInsetLeft(),i.getSystemWindowInsetTop(),i.getSystemWindowInsetRight(),i.getSystemWindowInsetBottom());return i;
        });
        setContentView(scroll);
        home("");
    }
    protected void onDestroy(){if(current==this){disconnect(null);current=null;}super.onDestroy();}
    protected void onPause(){resumed=false;super.onPause();}
    protected void onResume(){super.onResume();resumed=true;if(shareAlerts&&Alerts.instance==null)setSharing(false);}
    protected void onStop(){if(camera)stopVideo();super.onStop();}
    int dp(int d){return Math.round(d*getResources().getDisplayMetrics().density);}
    GradientDrawable bg(int color,int radius){
        GradientDrawable g=new GradientDrawable();g.setCornerRadius(dp(radius));g.setColor(color);return g;
    }
    void add(LinearLayout parent,View v,int h,int top){
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,h<0?h:dp(h));p.topMargin=dp(top);parent.addView(v,p);
    }
    TextView label(LinearLayout group,String value,int size,int color,int top){
        TextView t=new TextView(this);t.setText(value);t.setTextSize(size);t.setTextColor(color);t.setLineSpacing(dp(3),1);
        if(size>=18)t.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        if(size>=23)t.setLetterSpacing(-.04f);
        add(group,t,-2,top);return t;
    }
    Button button(LinearLayout group,String value,boolean primary,Runnable run){
        Button b=new Button(this);b.setAllCaps(false);b.setText(value);b.setTextSize(15);b.setTextColor(primary?Color.WHITE:purple);
        b.setBackground(bg(primary?purple:lite,15));b.setStateListAnimator(null);
        b.setOnClickListener(v->run.run());add(group,b,51,12);return b;
    }
    LinearLayout card(){
        LinearLayout group=new LinearLayout(this);group.setOrientation(LinearLayout.VERTICAL);
        group.setBackground(bg(Color.WHITE,22));group.setPadding(dp(20),dp(18),dp(20),dp(20));add(root,group,-2,18);return group;
    }
    void reset(){
        root.removeAllViews();root.setPadding(dp(22),dp(18),dp(22),dp(32));
        TextView mark=label(root,"Orbit",25,ink,0);
        mark.setGravity(Gravity.CENTER_VERTICAL);mark.setTypeface(Typeface.DEFAULT_BOLD);
        mark.setCompoundDrawablePadding(dp(10));
        android.graphics.drawable.Drawable icon=getDrawable(R.drawable.orbit);icon.setBounds(0,0,dp(36),dp(36));
        mark.setCompoundDrawables(icon,null,null,null);
        scroll.post(()->scroll.scrollTo(0,0));
    }
    void home(String reason){
        reset();
        label(root,"Connect to\nyour Mac.",38,ink,43).setTypeface(Typeface.DEFAULT_BOLD);
        label(root,"Open the Orbit website on your Mac. Scan the code on that page to pair this phone.",16,sub,12);
        LinearLayout box=card();
        ImageView scan=new ImageView(this);scan.setImageResource(R.drawable.scancode);add(box,scan,62,3);
        button(box,"Scan QR code",true,()->askCamera(SCAN));
        button(box,"Choose QR image",false,()->picker(IMAGE,"image/*"));
        if(!reason.isEmpty())label(root,reason,15,0xff973d53,18);
        label(root,"Private by default",19,ink,26);
        label(root,"Check the website address before connecting. Share only the files, screen or alerts you choose. Disconnect to end the session.",15,sub,7);
    }
    void askCamera(int request){
        if(checkSelfPermission(Manifest.permission.CAMERA)!=PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{Manifest.permission.CAMERA},request);
        else if(request==SCAN)startActivityForResult(new Intent(this,Scanner.class),SCAN);
        else if(peer!=null&&peer.connected)startVideo(false);
    }
    public void onRequestPermissionsResult(int request,String[] p,int[] granted){
        super.onRequestPermissionsResult(request,p,granted);if(request==POST)return;
        if(granted.length>0&&granted[0]==PackageManager.PERMISSION_GRANTED)askCamera(request);
        else tip("Camera access was not granted.");
    }
    void picker(int code,String type){
        try{startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(type),code);}
        catch(Exception e){tip("No file picker available.");}
    }
    void qrImage(Uri uri){
        new Thread(()->{
            try{
                BitmapFactory.Options options=new BitmapFactory.Options();options.inJustDecodeBounds=true;
                try(InputStream in=getContentResolver().openInputStream(uri)){BitmapFactory.decodeStream(in,null,options);}
                options.inJustDecodeBounds=false;options.inSampleSize=1;
                while(Math.max(options.outWidth,options.outHeight)/options.inSampleSize>1800)options.inSampleSize*=2;
                Bitmap b;
                try(InputStream in=getContentResolver().openInputStream(uri)){b=BitmapFactory.decodeStream(in,null,options);}
                int w=b.getWidth(),h=b.getHeight();int[] pix=new int[w*h];
                b.getPixels(pix,0,w,0,0,w,h);b.recycle();
                String value=Scanner.decode(new RGBLuminanceSource(w,h,pix));
                runOnUiThread(()->invite(value));
            }catch(Exception e){runOnUiThread(()->tip("Could not read that image."));}
        }).start();
    }
    void invite(String raw){
        if(isDestroyed()||peer!=null)return;
        try{
            Peer candidate=new Peer(this,raw);
            String code=candidate.key.substring(0,4).toUpperCase(Locale.ROOT);
            approve("Match "+code+" on your Mac",candidate.host+"\n\nOnly connect to a site you trust. The Mac can exchange files and text, see your battery, ring this phone and control playback. Other sharing starts here.","Connect",()->{
                peer=candidate;reset();label(root,"Connecting…",32,ink,50);
                label(root,peer.host,15,sub,12);button(root,"Cancel",false,()->disconnect("Pairing cancelled."));
                peer.start();
            },()->{});
        }catch(Exception e){tip("Use a current Orbit QR code from an HTTPS site.");}
    }
    void approve(String title,String detail,String positive,Runnable yes,Runnable no){
        if(isDestroyed()||isFinishing()||approval!=null&&approval.isShowing()){no.run();return;}
        approval=new AlertDialog.Builder(this).setTitle(title).setMessage(detail)
            .setPositiveButton(positive,(d,w)->yes.run()).setNegativeButton("Cancel",(d,w)->no.run())
            .setOnCancelListener(d->no.run()).show();
    }
    void opened(){
        transfer=new Transfer(this);reset();peer.send(packet("features","sync",true));
        label(root,"Mac connected",30,ink,24).setTypeface(Typeface.DEFAULT_BOLD);
        label(root,peer.host,14,0xff147661,5);
        Button off=button(root,"Disconnect",false,()->disconnect("Session ended."));
        off.setTextColor(0xffae3248);off.setBackground(bg(0xffffeaee,15));
        LinearLayout files=card();
        label(files,"Files & clipboard",20,ink,0);
        fileStatus=label(files,"Choose a file up to 100 MB.",14,sub,6);
        button(files,"Send file",true,()->picker(FILE,"*/*"));
        sync=new Sync(this,files);
        button(files,"Send text manually",false,this::note);
        inbox=label(files,"Text from your Mac will appear here.",14,sub,16);inbox.setTextIsSelectable(true);
        button(files,"Copy received text",false,()->{
            if(inbox.getTag()==null){tip("No text received yet.");return;}
            getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("Orbit",inbox.getText()));tip("Copied.");
        });
        LinearLayout stream=card();label(stream,"Live view",20,ink,0);
        videoState=label(stream,"View only. No microphone audio.",14,sub,5);
        screenButton=button(stream,"Share screen",false,()->{
            try{startActivityForResult(getSystemService(MediaProjectionManager.class).createScreenCaptureIntent(),SCREEN);}
            catch(Exception e){tip("Screen capture is unavailable.");}
        });
        cameraButton=button(stream,"Share camera",false,()->askCamera(CAMERA));
        stopButton=button(stream,"Stop sharing",true,this::stopVideo);stopButton.setVisibility(View.GONE);
        LinearLayout alerts=card();label(alerts,"Notifications",20,ink,0);
        alertState=label(alerts,"Sharing is off. Enable to show current and new alerts.",14,sub,6);
        alertButton=button(alerts,"Share notifications",false,()->{
            if(shareAlerts){setSharing(false);return;}
            if(Alerts.instance==null){
                approve("Allow notification access?","Android notification access lets Orbit read alerts from other apps. This may include private information. After granting access, return here and tap Share notifications again.","Open settings",()->{
                    try{startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));}catch(Exception e){tip("Notification access unavailable.");}
                },()->{});return;
            }
            approve("Share new notifications?","Current and new alerts may include private messages and sensitive codes. They will be visible in this Mac tab until disconnected. You can stop sharing at any time.","Share",()->setSharing(true),()->{});
        });
        if(resumed)try{
            startForegroundService(new Intent(this,Session.class).setAction("session"));
            if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)
                requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},POST);
        }catch(Exception e){tip("Keep Orbit open for this session.");}
    }
    void setSharing(boolean enabled){
        shareAlerts=enabled;
        if(peer!=null)peer.send(packet("alerts","enabled",enabled));
        if(enabled&&Alerts.instance!=null)Alerts.instance.snapshot();
        if(!enabled&&Alerts.instance!=null)Alerts.instance.clear();
        alertState.setText(enabled?"Sharing current and new alerts with this Mac.":"Sharing is off. Enable to show current and new alerts.");
        alertButton.setText(enabled?"Stop notification sharing":"Share notifications");
    }
    void note(){
        EditText input=new EditText(this);input.setHint("Type or paste text");input.setMinLines(3);
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(7000)});
        approval=new AlertDialog.Builder(this).setTitle("Send text").setView(input).setNegativeButton("Cancel",null)
            .setPositiveButton("Send",(d,w)->{if(input.length()>0&&peer!=null)peer.send(packet("note","text",input.getText().toString()));}).show();
    }
    void startVideo(boolean screen){
        if(video||peer==null||!peer.connected)return;
        try{
            video=true;camera=!screen;
            peer.startCapture(screen?projection:null);
            projection=null;
            stopButton.setVisibility(View.VISIBLE);screenButton.setVisibility(View.GONE);cameraButton.setVisibility(View.GONE);
            videoState.setText(screen?"Sharing your screen. Avoid opening private apps.":"Sharing rear camera. Keep Orbit open.");
        }catch(Exception e){stopVideo();tip("Unable to start video.");}
    }
    void stopVideo(){
        projection=null;
        if(!video)return;
        camera=video=false;
        if(peer!=null)peer.stopCapture();
        videoState.setText("Sharing stopped.");stopButton.setVisibility(View.GONE);
        screenButton.setVisibility(View.VISIBLE);cameraButton.setVisibility(View.VISIBLE);
        if(resumed&&peer!=null)try{startService(new Intent(this,Session.class).setAction("session"));}catch(Exception ignored){}
    }
    void tip(String s){Toast.makeText(this,s,Toast.LENGTH_SHORT).show();}
    void message(String value){if(peer!=null)peer.send(packet("message","text",value));}
    void battery(){
        BatteryManager bm=getSystemService(BatteryManager.class);
        peer.send(packet("phone","model",Build.MODEL,"battery",bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY),"charging",bm.isCharging()));
    }
    void confirmReply(Notification.Action action,String text,String id){
        approve("Approve reply to "+action.actionIntent.getCreatorPackage()+"?",text,"Send reply",()->{
            if(Alerts.instance!=null)Alerts.instance.submit(this,action,text,id);
        },()->message("Reply declined."));
    }
    void quiet(){if(ringing!=null){ringing.stop();ringing=null;}}
    void handle(JSONObject p)throws Exception{
        String value=p.optString("text"),type=p.getString("t");
        switch(type){
            case "ping":peer.send(packet("pong"));break;
            case "bye":disconnect("Mac disconnected.");break;
            case "file":transfer.incoming(p);break;
            case "end":transfer.finish(p);break;
            case "accept":case "saved":case "decline":transfer.respond(p);break;
            case "syncRequest":sync.request();break;
            case "syncOff":sync.stop();break;
            case "clip":sync.receive(value);break;
            case "note":inbox.setText(value);inbox.setTag(true);message("Text received on Android.");tip("New text from Mac.");break;
            case "reply":if(shareAlerts&&Alerts.instance!=null)Alerts.instance.reply(this,p);break;
            case "stop":stopVideo();break;
            case "ring":
                quiet();
                ringing=RingtoneManager.getRingtone(this,RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE));
                if(ringing==null){message("Ringtone unavailable.");break;}
                ringing.play();Ringtone sound=ringing;
                main.postDelayed(()->{if(sound==ringing)quiet();},9000);message("Ring requested for 9 seconds.");break;
            case "quiet":quiet();message("Ringtone stopped.");break;
            case "previous":case "next":case "toggle":
                int k=type.equals("previous")?88:type.equals("next")?87:85;
                AudioManager audio=getSystemService(AudioManager.class);
                audio.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,k));audio.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_UP,k));message("Playback command sent.");break;
            case "draft":
                String number=p.optString("number");
                if(!number.matches("[+]?[0-9 ()-]{3,25}"))break;
                approve("Draft to "+number,value,"Open Messages",()->{
                    try{startActivity(new Intent(Intent.ACTION_SENDTO,Uri.fromParts("smsto",number,null)).putExtra("sms_body",value));}
                    catch(Exception e){message("No SMS app available.");}
                },()->message("Draft dismissed."));break;
        }
    }
    void disconnect(String reason){
        if(approval!=null)approval.dismiss();
        if(sync!=null){sync.stop();sync=null;}
        quiet();shareAlerts=false;if(Alerts.instance!=null)Alerts.instance.clear();
        if(peer!=null)peer.close();peer=null;
        if(inbox!=null){inbox.setText("");inbox=null;}
        if(transfer!=null)transfer.close();transfer=null;
        video=camera=false;projection=null;
        stopService(new Intent(this,Session.class));
        if(reason!=null&&!isDestroyed())home(reason);
    }
    protected void onActivityResult(int req,int result,Intent data){
        super.onActivityResult(req,result,data);
        boolean ok=result==RESULT_OK&&data!=null;
        if(req==SCAN&&ok)invite(data.getStringExtra("qr"));
        if(req==IMAGE&&ok)qrImage(data.getData());
        if(peer==null||!peer.connected)return;
        if(req==FILE&&ok)transfer.offer(data.getData());
        if(req==SAVE)transfer.destination(ok?data.getData():null);
        if(req==SCREEN&&ok){
            projection=data;
            try{startForegroundService(new Intent(this,Session.class).setAction("project"));}
            catch(Exception e){projection=null;tip("Could not start screen sharing.");}
        }
    }
}
