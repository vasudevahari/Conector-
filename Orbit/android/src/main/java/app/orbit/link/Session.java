package app.orbit.link;

import android.app.*;
import android.os.IBinder;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;

public class Session extends Service {
    public IBinder onBind(Intent i){return null;}
    public int onStartCommand(Intent intent,int flags,int startId){
        Main main=Main.current;
        if(main==null||main.peer==null||"close".equals(intent.getAction())){
            if(main!=null)main.disconnect("Disconnected");
            stopSelf();return START_NOT_STICKY;
        }
        NotificationManager nm=getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("session","Connected Mac",NotificationManager.IMPORTANCE_LOW));
        int f=PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT;
        PendingIntent stop=PendingIntent.getService(this,1,new Intent(this,Session.class).setAction("close"),f);
        PendingIntent open=PendingIntent.getActivity(this,0,new Intent(this,Main.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),f);
        boolean show="project".equals(intent.getAction())&&main.projection!=null;
        Notification n=new Notification.Builder(this,"session").setContentTitle(show?"Orbit · Sharing screen":"Orbit · Mac connected")
            .setContentText(main.peer.host).setSmallIcon(R.drawable.mark).setContentIntent(open).setOngoing(true)
            .addAction(new Notification.Action.Builder(null,"Disconnect",stop).build()).build();
        int type=ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC;
        if(show)type|=ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION;
        try{
            if(Build.VERSION.SDK_INT>=29)startForeground(7,n,type);else startForeground(7,n);
            if(show)main.startVideo(true);
        }catch(Exception e){main.disconnect("Android stopped sharing. Reopen Orbit and try again.");}
        return START_NOT_STICKY;
    }
    @Override public void onTimeout(int id,int type){if(Main.current!=null)Main.current.disconnect("Android session timeout");stopSelf();}
    public void onTaskRemoved(Intent i){if(Main.current!=null)Main.current.disconnect("Disconnected");stopSelf();}
}
