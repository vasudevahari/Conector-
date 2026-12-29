package app.orbit.link;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.provider.OpenableColumns;
import android.widget.*;
import org.json.JSONObject;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import static app.orbit.link.Peer.packet;

final class Transfer {
    final Main app;
    final Peer peer;
    static final long LIMIT=104857600L;
    final ExecutorService writer=Executors.newSingleThreadExecutor();
    String inId,outId;
    Uri source;
    long expected,got,sourceSize;
    OutputStream dest;
    boolean writing,reading;
    Transfer(Main app){this.app=app;peer=app.peer;}
    void close(){
        writer.execute(()->{try{if(dest!=null)dest.close();}catch(Exception ignored){}});
        writer.shutdown();
    }
    void incoming(JSONObject o){
        long size=o.optLong("size",-1);
        String id=o.optString("id");
        if(inId!=null||size<0||size>LIMIT){peer.send(packet("decline","id",id));return;}
        String name=o.optString("name","Orbit file").replaceAll("[/\\\\\\p{Cntrl}]","_");
        inId=id;expected=size;got=0;
        app.approve("File from your Mac",name+"  ·  "+format(size)+"\nChoose where to save this file.","Save as",()->{
            try{app.startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("application/octet-stream").putExtra(Intent.EXTRA_TITLE,name),Main.SAVE);}
            catch(Exception e){destination(null);}
        },()->destination(null));
    }
    void destination(Uri uri){
        if(inId==null)return;
        if(uri==null){peer.send(packet("decline","id",inId));inId=null;return;}
        try{
            dest=new BufferedOutputStream(Objects.requireNonNull(app.getContentResolver().openOutputStream(uri,"wt")));
            writing=true;
            peer.send(packet("accept","id",inId));app.fileStatus.setText("Receiving file…");
        }catch(Exception e){destination(null);app.tip("Cannot save in this folder.");}
    }
    void write(byte[] bytes)throws IOException{
        if(!writing||got+bytes.length>expected)throw new IOException();
        got+=bytes.length;
        writer.execute(()->{try{dest.write(bytes);}catch(Exception e){peer.fail("Could not write file.");}});
    }
    void finish(JSONObject o)throws IOException{
        if(!writing||!o.optString("id").equals(inId)||got!=expected)throw new IOException();
        writing=false;
        writer.execute(()->{
            try{
                dest.close();dest=null;
                peer.ui(()->{peer.send(packet("saved","id",inId));inId=null;app.fileStatus.setText("File saved  ·  "+format(got));});
            }catch(Exception e){peer.fail("Could not finish saving file.");}
        });
    }
    static String format(long n){return n>=1048576?String.format(Locale.US,"%.1f MB",n/1048576.0):Math.max(1,n/1024)+" KB";}
    void offer(Uri uri){
        if(outId!=null){app.tip("A file is already being sent.");return;}
        try(Cursor cur=app.getContentResolver().query(uri,new String[]{OpenableColumns.DISPLAY_NAME,OpenableColumns.SIZE},null,null,null)){
            if(cur==null||!cur.moveToFirst()||cur.isNull(1))throw new IOException();
            String name=cur.getString(0);sourceSize=cur.getLong(1);
            if(sourceSize>LIMIT||sourceSize<0){app.tip("Choose a file up to 100 MB.");return;}
            source=uri;outId=UUID.randomUUID().toString();
            peer.send(packet("file","id",outId,"name",name,"size",sourceSize));
            app.fileStatus.setText("Sending  ·  "+format(sourceSize));
        }catch(Exception e){app.tip("Select a local file with a known size.");}
    }
    void respond(JSONObject o){
        if(!o.optString("id").equals(outId))return;
        if(!o.optString("t").equals("accept")){
            app.fileStatus.setText(o.optString("t").equals("saved")?"Received in your Mac tab":"Mac could not receive file");
            outId=null;source=null;reading=false;return;
        }
        if(reading)return;
        reading=true;
        final Uri file=source;final String id=outId;
        new Thread(()->{
            try(InputStream in=app.getContentResolver().openInputStream(file)){
                byte[] chunk=new byte[12288];int count;
                while(!peer.closed&&(count=in.read(chunk))!=-1){
                    while(peer.busy())Thread.sleep(20);
                    if(!peer.sendBytes(Arrays.copyOf(chunk,count),true))throw new IOException();
                }
                peer.send(packet("end","id",id));
            }catch(Exception e){peer.fail("File transfer stopped.");}
        },"Send file").start();
    }
}
