package app.orbit.link;

import android.net.Uri;
import android.os.*;
import android.content.Intent;
import android.media.projection.MediaProjection;
import android.util.DisplayMetrics;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.TimeUnit;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.json.*;
import org.webrtc.*;
import okhttp3.*;

final class Peer implements PeerConnection.Observer,DataChannel.Observer {
    private static final OkHttpClient HTTP=new OkHttpClient.Builder().followRedirects(false)
        .followSslRedirects(false).pingInterval(17,TimeUnit.SECONDS).build();
    private static PeerConnectionFactory factory;
    private static EglBase egl;
    private final Main app;
    final String host,id,key;
    private final Handler main=new Handler(Looper.getMainLooper());
    private WebSocket socket;
    private PeerConnection pc;
    private DataChannel dc;
    private VideoTrack track;
    private VideoSource source;
    private SurfaceTextureHelper helper;
    private VideoCapturer capturer;
    private final List<IceCandidate> candidates=new ArrayList<>();
    private boolean remoteSet,offered;
    volatile boolean connected,closed;
    private long last;
    private int captureSequence;
    private static final java.nio.charset.Charset UTF8=StandardCharsets.UTF_8;

    Peer(Main app,String raw){
        this.app=app;
        if(raw==null||raw.length()>700)throw new IllegalArgumentException();
        Uri url=Uri.parse(raw);
        if(!"orbit".equals(url.getScheme())||!"pair".equals(url.getAuthority()))throw new IllegalArgumentException();
        host=url.getQueryParameter("server");id=url.getQueryParameter("id");key=url.getQueryParameter("key");
        if(!id.matches("[0-9a-f]{32}")||!key.matches("[0-9a-f]{48}")||
          !host.matches("https://[a-zA-Z0-9.-]+(:[0-9]{1,5})?|http://(127[.]0[.]0[.]1|localhost)(:[0-9]{1,5})?"))throw new IllegalArgumentException();
        HttpUrl parsed=HttpUrl.parse(host);
        if(parsed==null||!parsed.toString().equals(host+"/"))throw new IllegalArgumentException();
    }
    static JSONObject packet(String type,Object... args){
        JSONObject o=new JSONObject();
        try{if(type!=null)o.put("t",type);for(int i=0;i<args.length;i+=2)o.put((String)args[i],args[i+1]);}
        catch(JSONException ex){throw new IllegalArgumentException(ex);}
        return o;
    }
    void ui(Runnable task){main.post(()->{if(!closed&&this==app.peer)task.run();});}
    void fail(String why){ui(()->app.disconnect(why));}
    void start(){
        socket=HTTP.newWebSocket(new Request.Builder().url(host+"/pair").build(),new WebSocketListener(){
            public void onOpen(WebSocket s,Response r){s.send(packet(null,"role","phone","id",id).toString());}
            public void onMessage(WebSocket s,String text){ui(()->signal(text));}
            public void onClosing(WebSocket s,int code,String reason){s.close(1000,null);if(!connected)fail("QR expired or already used. Scan the new code.");}
            public void onFailure(WebSocket s,Throwable e,Response response){if(!connected)fail("Cannot reach the website. Check the network and scan again.");}
        });
        main.postDelayed(()->{if(!connected)fail("No connection. Try the same Wi-Fi or a TURN relay.");},40000);
    }
    private String auth(String role,String data)throws Exception{
        Mac mac=Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(key.getBytes(UTF8),"HmacSHA256"));
        byte[] bytes=mac.doFinal((id+"|"+role+"|"+data).getBytes(UTF8));
        StringBuilder sb=new StringBuilder();
        for(byte b:bytes)sb.append(String.format(Locale.ROOT,"%02x",b&255));
        return sb.toString();
    }
    private void post(JSONObject o){
        try{
            String body=o.toString();
            socket.send(packet(null,"body",body,"mac",auth("phone",body)).toString());
        }catch(Exception e){fail("Pairing failed.");}
    }
    private void signal(String text){
        try{
            JSONObject o=new JSONObject(text);
            if("joined".equals(o.getString("type"))&&pc==null){init(o.getJSONArray("ice"));return;}
            String body=o.getString("body");
            if(!MessageDigest.isEqual(auth("mac",body).getBytes(UTF8),o.getString("mac").getBytes(UTF8)))throw new SecurityException();
            JSONObject data=new JSONObject(body);
            if(data.has("sdp")&&!offered){
                offered=true;
                pc.setRemoteDescription(new Sdp(){
                    public void onSetSuccess(){ui(()->{
                        remoteSet=true;
                        for(IceCandidate c:candidates)pc.addIceCandidate(c);
                        candidates.clear();
                        pc.createAnswer(new Sdp(){
                            public void onCreateSuccess(SessionDescription answer){ui(()->pc.setLocalDescription(new Sdp(){
                                public void onSetSuccess(){ui(()->post(packet(null,"sdp",answer.description)));}
                            },answer));}
                        },new MediaConstraints());
                    });}
                },new SessionDescription(SessionDescription.Type.OFFER,data.getString("sdp")));
            }else{
                JSONObject i=data.getJSONObject("ice");
                IceCandidate c=new IceCandidate(i.getString("sdpMid"),i.getInt("sdpMLineIndex"),i.getString("candidate"));
                if(remoteSet)pc.addIceCandidate(c);else if(candidates.size()<100)candidates.add(c);
            }
        }catch(Exception e){fail("Could not verify this Mac. Scan a fresh code.");}
    }
    private void init(JSONArray servers)throws Exception {
        if(factory==null){
            PeerConnectionFactory.initialize(PeerConnectionFactory.InitializationOptions.builder(app.getApplicationContext()).createInitializationOptions());
            egl=EglBase.create();
            factory=PeerConnectionFactory.builder().setVideoEncoderFactory(new DefaultVideoEncoderFactory(egl.getEglBaseContext(),true,true))
                .setVideoDecoderFactory(new DefaultVideoDecoderFactory(egl.getEglBaseContext())).createPeerConnectionFactory();
        }
        List<PeerConnection.IceServer> ice=new ArrayList<>();
        for(int n=0;n<servers.length()&&n<4;n++){
            JSONObject item=servers.getJSONObject(n);
            ice.add(PeerConnection.IceServer.builder(item.getString("urls")).setUsername(item.optString("username"))
                .setPassword(item.optString("credential")).createIceServer());
        }
        PeerConnection.RTCConfiguration config=new PeerConnection.RTCConfiguration(ice);
        config.sdpSemantics=PeerConnection.SdpSemantics.UNIFIED_PLAN;
        pc=factory.createPeerConnection(config,this);
        source=factory.createVideoSource(true);
        track=factory.createVideoTrack("view",source);
        pc.addTrack(track,Collections.singletonList("orbit"));
    }
    private class Sdp implements SdpObserver{
        public void onCreateSuccess(SessionDescription s){}
        public void onSetSuccess(){}
        public void onCreateFailure(String reason){fail("Could not negotiate video.");}
        public void onSetFailure(String reason){fail("Incompatible connection. Try another browser.");}
    }
    public void onIceCandidate(IceCandidate c){ui(()->post(packet(null,"ice",packet(null,"candidate",c.sdp,"sdpMid",c.sdpMid,"sdpMLineIndex",c.sdpMLineIndex))));}
    public void onDataChannel(DataChannel channel){ui(()->{
        if(dc!=null||!"orbit".equals(channel.label())){channel.dispose();return;}
        dc=channel;dc.registerObserver(this);onStateChange();
    });}
    public void onStateChange(){ui(()->{
        if(dc.state()==DataChannel.State.OPEN&&!connected){
            connected=true;last=SystemClock.elapsedRealtime();app.opened();heartbeat();
        }else if(dc.state()==DataChannel.State.CLOSED)fail("Mac disconnected.");
    });}
    private void heartbeat(){
        if(closed)return;
        if(SystemClock.elapsedRealtime()-last>90000){fail("Mac connection lost.");return;}
        app.battery();main.postDelayed(this::heartbeat,20000);
    }
    public void onMessage(DataChannel.Buffer buffer){
        if(buffer.data.remaining()>65536){fail("Invalid message.");return;}
        byte[] bytes=new byte[buffer.data.remaining()];buffer.data.get(bytes);
        ui(()->{
            last=SystemClock.elapsedRealtime();
            try{
                if(buffer.binary)app.transfer.write(bytes);
                else app.handle(new JSONObject(new String(bytes,UTF8)));
            }catch(Exception e){fail("Transfer interrupted. Please reconnect.");}
        });
    }
    public void onConnectionChange(PeerConnection.PeerConnectionState state){
        if(state==PeerConnection.PeerConnectionState.FAILED)fail("Connection lost. Try the same Wi-Fi.");
    }
    public void onBufferedAmountChange(long n){}
    public void onSignalingChange(PeerConnection.SignalingState s){}
    public void onIceConnectionChange(PeerConnection.IceConnectionState s){}
    public void onIceConnectionReceivingChange(boolean b){}
    public void onIceGatheringChange(PeerConnection.IceGatheringState s){}
    public void onIceCandidatesRemoved(IceCandidate[] candidates){}
    public void onAddStream(MediaStream stream){}
    public void onRemoveStream(MediaStream stream){}
    public void onRenegotiationNeeded(){}
    void send(JSONObject msg){sendBytes(msg.toString().getBytes(UTF8),false);}
    synchronized boolean sendBytes(byte[] bytes,boolean binary){
        return connected&&!closed&&dc!=null&&dc.send(new DataChannel.Buffer(ByteBuffer.wrap(bytes),binary));
    }
    synchronized boolean busy(){return !closed&&dc!=null&&dc.bufferedAmount()>262144;}
    void startCapture(Intent projection){
        boolean screen=projection!=null;
        int generation=++captureSequence;
        Runnable ended=()->ui(()->{if(captureSequence==generation)app.stopVideo();});
        if(screen){
            capturer=new ScreenCapturerAndroid(projection,new MediaProjection.Callback(){public void onStop(){ended.run();}});
        }else{
            CameraEnumerator cameras=Camera2Enumerator.isSupported(app)?new Camera2Enumerator(app):new Camera1Enumerator(true);
            String[] devices=cameras.getDeviceNames();
            String device=devices[0];
            for(String d:devices)if(cameras.isBackFacing(d)){device=d;break;}
            capturer=cameras.createCapturer(device,new CameraVideoCapturer.CameraEventsHandler(){
                public void onCameraError(String msg){ended.run();}
                public void onCameraDisconnected(){ended.run();}
                public void onCameraFreezed(String msg){ended.run();}
                public void onCameraOpening(String name){}
                public void onFirstFrameAvailable(){}
                public void onCameraClosed(){}
            });
        }
        helper=SurfaceTextureHelper.create("OrbitCapture",egl.getEglBaseContext());
        source.setIsScreencast(screen);
        capturer.initialize(helper,app.getApplicationContext(),source.getCapturerObserver());
        DisplayMetrics d=app.getResources().getDisplayMetrics();
        float ratio=Math.min(1f,1280f/Math.max(d.widthPixels,d.heightPixels));
        int w=screen?2*Math.round(d.widthPixels*ratio/2):1280;
        int h=screen?2*Math.round(d.heightPixels*ratio/2):720;
        capturer.startCapture(w,h,24);
        send(packet("video","active",true));
    }
    void stopCapture(){
        captureSequence++;
        if(capturer!=null){
            try{capturer.stopCapture();}catch(Exception ignored){}
            try{capturer.dispose();}catch(Exception ignored){}
            capturer=null;
        }
        if(helper!=null){helper.dispose();helper=null;}
        send(packet("video","active",false));
    }
    synchronized void close(){
        if(closed)return;
        send(packet("bye"));closed=true;connected=false;
        main.removeCallbacksAndMessages(null);
        if(socket!=null)socket.close(1000,"Closed");
        stopCapture();
        if(dc!=null){dc.unregisterObserver();dc.close();dc.dispose();dc=null;}
        if(pc!=null){pc.dispose();pc=null;}
        if(track!=null)track.dispose();
        if(source!=null)source.dispose();
    }
}
