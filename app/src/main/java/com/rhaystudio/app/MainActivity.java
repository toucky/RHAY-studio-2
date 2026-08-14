package com.rhaystudio.app;

import android.Manifest;
import android.app.Activity;
import android.content.*;
import android.content.pm.PackageManager;
import android.media.*;
import android.net.Uri;
import android.os.*;
import android.provider.MediaStore;
import android.util.Base64;
import android.view.ViewGroup;
import android.webkit.*;

import androidx.webkit.WebViewAssetLoader;
import androidx.webkit.WebViewClientCompat;

import java.io.*;

public class MainActivity extends Activity {
    private static final int REQ_MIC=7001, REQ_FILE=7002;
    private WebView webView;
    private PermissionRequest pendingWebPermission;
    private ValueCallback<Uri[]> filePathCallback;
    private RhayBridge bridge;

    @Override protected void onCreate(Bundle b){
        super.onCreate(b);
        if(Build.VERSION.SDK_INT>=29){try{
            AudioManager am=(AudioManager)getSystemService(Context.AUDIO_SERVICE);
            if(am!=null)am.setAllowedCapturePolicy(AudioAttributes.ALLOW_CAPTURE_BY_ALL);
        }catch(Throwable ignored){}}
        setVolumeControlStream(AudioManager.STREAM_MUSIC);
        webView=new WebView(this);
        webView.setLayoutParams(new ViewGroup.LayoutParams(-1,-1));
        setContentView(webView);
        WebSettings s=webView.getSettings();
        s.setJavaScriptEnabled(true);s.setDomStorageEnabled(true);s.setDatabaseEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);s.setAllowContentAccess(true);s.setAllowFileAccess(true);
        if(Build.VERSION.SDK_INT>=21)s.setMixedContentMode(WebSettings.MIXED_CONTENT_ALWAYS_ALLOW);
        if(Build.VERSION.SDK_INT>=23)s.setOffscreenPreRaster(true);
        if(Build.VERSION.SDK_INT>=26)webView.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT,true);
        webView.setBackgroundColor(0xFF0C0F14);
        bridge=new RhayBridge(this);webView.addJavascriptInterface(bridge,"RhayAndroid");
        final WebViewAssetLoader loader=new WebViewAssetLoader.Builder()
                .addPathHandler("/assets/",new WebViewAssetLoader.AssetsPathHandler(this)).build();
        webView.setWebViewClient(new WebViewClientCompat(){
            @Override public WebResourceResponse shouldInterceptRequest(WebView v,WebResourceRequest r){return loader.shouldInterceptRequest(r.getUrl());}
            @Override @SuppressWarnings("deprecation") public WebResourceResponse shouldInterceptRequest(WebView v,String u){return loader.shouldInterceptRequest(Uri.parse(u));}
        });
        webView.setWebChromeClient(new WebChromeClient(){
            @Override public void onPermissionRequest(PermissionRequest r){runOnUiThread(()->{
                boolean audio=false;for(String x:r.getResources())if(PermissionRequest.RESOURCE_AUDIO_CAPTURE.equals(x)){audio=true;break;}
                if(!audio){r.deny();return;}
                if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED)r.grant(new String[]{PermissionRequest.RESOURCE_AUDIO_CAPTURE});
                else{pendingWebPermission=r;requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},REQ_MIC);}
            });}
            @Override public boolean onShowFileChooser(WebView w,ValueCallback<Uri[]> cb,FileChooserParams p){
                if(filePathCallback!=null)filePathCallback.onReceiveValue(null);filePathCallback=cb;
                Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);i.addCategory(Intent.CATEGORY_OPENABLE);i.setType("*/*");
                i.putExtra(Intent.EXTRA_MIME_TYPES,new String[]{"audio/*","application/octet-stream","application/x-rhay-project"});
                try{startActivityForResult(i,REQ_FILE);return true;}catch(Throwable e){filePathCallback=null;return false;}
            }
        });
        webView.loadUrl("https://appassets.androidplatform.net/assets/index.html");
    }

    @Override public void onRequestPermissionsResult(int c,String[] p,int[] g){
        super.onRequestPermissionsResult(c,p,g);
        if(c==REQ_MIC&&pendingWebPermission!=null){PermissionRequest r=pendingWebPermission;pendingWebPermission=null;
            if(g.length>0&&g[0]==PackageManager.PERMISSION_GRANTED)r.grant(new String[]{PermissionRequest.RESOURCE_AUDIO_CAPTURE});else r.deny();}
    }
    @Override protected void onActivityResult(int c,int result,Intent data){
        super.onActivityResult(c,result,data);
        if(c==REQ_FILE&&filePathCallback!=null){Uri[] out=null;
            if(result==RESULT_OK&&data!=null){if(data.getData()!=null)out=new Uri[]{data.getData()};else if(data.getClipData()!=null){ClipData cl=data.getClipData();out=new Uri[cl.getItemCount()];for(int i=0;i<cl.getItemCount();i++)out[i]=cl.getItemAt(i).getUri();}}
            filePathCallback.onReceiveValue(out);filePathCallback=null;}
    }
    @Override public void onBackPressed(){if(webView!=null&&webView.canGoBack())webView.goBack();else super.onBackPressed();}
    @Override protected void onDestroy(){if(bridge!=null)bridge.releaseAll();if(webView!=null){webView.removeJavascriptInterface("RhayAndroid");webView.destroy();}super.onDestroy();}

    public static class RhayBridge{
        private final MainActivity a;private final SharedPreferences prefs;private final Object micLock=new Object(),saveLock=new Object();
        private AudioRecord rec;private Thread micThread;private volatile boolean running=false;private ByteArrayOutputStream pending=new ByteArrayOutputStream();private int rate=48000;
        private String folder="Rhay Studio";private OutputStream saveStream;private Uri saveUri;private boolean savePending=false;
        RhayBridge(MainActivity x){a=x;prefs=a.getSharedPreferences("rhay_studio",Context.MODE_PRIVATE);}
        @JavascriptInterface public boolean micGranted(){return a.checkSelfPermission(Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED;}
        @JavascriptInterface public void askMic(){a.runOnUiThread(()->{if(!micGranted())a.requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},REQ_MIC);});}
        private AudioRecord make(int src,int sr){try{int min=AudioRecord.getMinBufferSize(sr,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT);if(min<=0)return null;AudioRecord r=new AudioRecord(src,sr,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT,Math.max(4096,min*2));if(r.getState()!=AudioRecord.STATE_INITIALIZED){r.release();return null;}return r;}catch(Throwable e){return null;}}
        @JavascriptInterface public String micStart(){synchronized(micLock){
            if(!micGranted())return "ERR:permission";if(running||rec!=null)return "ERR:busy";
            int[] rates={48000,44100};int[] sources=Build.VERSION.SDK_INT>=24?new int[]{MediaRecorder.AudioSource.UNPROCESSED,MediaRecorder.AudioSource.VOICE_RECOGNITION,MediaRecorder.AudioSource.MIC}:new int[]{MediaRecorder.AudioSource.VOICE_RECOGNITION,MediaRecorder.AudioSource.MIC};
            AudioRecord chosen=null;int chosenRate=48000;
            for(int sr:rates){for(int src:sources){chosen=make(src,sr);if(chosen!=null){try{chosen.startRecording();if(chosen.getRecordingState()==AudioRecord.RECORDSTATE_RECORDING){chosenRate=sr;break;}}catch(Throwable ignored){}try{chosen.release();}catch(Throwable ignored){}chosen=null;}}if(chosen!=null)break;}
            if(chosen==null)return "ERR:micro";rec=chosen;rate=chosenRate;pending=new ByteArrayOutputStream();running=true;
            micThread=new Thread(()->{byte[] b=new byte[4096];while(running){AudioRecord r=rec;if(r==null)break;int n;try{n=r.read(b,0,b.length);}catch(Throwable e){break;}if(n>0)synchronized(micLock){try{pending.write(b,0,n);}catch(Throwable ignored){}}}},"RhayMicCapture");micThread.setPriority(Thread.MAX_PRIORITY);micThread.start();return "";
        }}
        private String drain(){byte[] d=pending.toByteArray();pending.reset();return d.length==0?"":Base64.encodeToString(d,Base64.NO_WRAP);}
        @JavascriptInterface public String micPull(){synchronized(micLock){return drain();}}
        @JavascriptInterface public String micStop(){Thread t;AudioRecord r;synchronized(micLock){running=false;t=micThread;micThread=null;r=rec;}if(r!=null)try{r.stop();}catch(Throwable ignored){}if(t!=null)try{t.join(700);}catch(InterruptedException e){Thread.currentThread().interrupt();}synchronized(micLock){if(rec!=null){try{rec.release();}catch(Throwable ignored){}rec=null;}return drain();}}
        @JavascriptInterface public int micRate(){return rate;}
        @JavascriptInterface public String prefGet(String k){return prefs.getString(String.valueOf(k),"");}
        @JavascriptInterface public void prefSet(String k,String v){prefs.edit().putString(String.valueOf(k),String.valueOf(v)).apply();}
        @JavascriptInterface public boolean copyText(String t){try{ClipboardManager c=(ClipboardManager)a.getSystemService(Context.CLIPBOARD_SERVICE);if(c==null)return false;c.setPrimaryClip(ClipData.newPlainText("Rhay Studio",t==null?"":t));return true;}catch(Throwable e){return false;}}
        private String clean(String s){if(s==null)return "";return s.replaceAll("[<>:\"/\\\\|?*]","-").replace("..","-").trim();}
        private String cleanFolder(String f){f=f==null?"Rhay Studio":f.replace('\\','/').trim();StringBuilder o=new StringBuilder();for(String p:f.split("/")){String c=clean(p);if(c.isEmpty()||".".equals(c)||"..".equals(c))continue;if(o.length()>0)o.append('/');o.append(c);}return o.length()==0?"Rhay Studio":o.toString();}
        @JavascriptInterface public String setExportFolder(String f){folder=cleanFolder(f);return "";}
        @JavascriptInterface public String saveStart(String name,String mime){synchronized(saveLock){closeSave(false);String n=clean(name);if(n.isEmpty())n="Rhay-Studio.bin";String mt=(mime==null||mime.trim().isEmpty())?"application/octet-stream":mime.trim();try{
            if(Build.VERSION.SDK_INT>=29){ContentValues v=new ContentValues();v.put(MediaStore.MediaColumns.DISPLAY_NAME,n);v.put(MediaStore.MediaColumns.MIME_TYPE,mt);v.put(MediaStore.MediaColumns.RELATIVE_PATH,Environment.DIRECTORY_MUSIC+"/"+cleanFolder(folder));v.put(MediaStore.MediaColumns.IS_PENDING,1);Uri col=mt.startsWith("audio/")?MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY):MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY);ContentResolver cr=a.getContentResolver();saveUri=cr.insert(col,v);if(saveUri==null)return "ERR:creation";saveStream=cr.openOutputStream(saveUri,"w");if(saveStream==null){cr.delete(saveUri,null,null);saveUri=null;return "ERR:stream";}savePending=true;
            }else{File base=Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC),dir=new File(base,cleanFolder(folder));if(!dir.exists()&&!dir.mkdirs())return "ERR:dossier";saveStream=new FileOutputStream(new File(dir,n));}
            return "";}catch(Throwable e){closeSave(false);return "ERR:"+e.getClass().getSimpleName()+":"+String.valueOf(e.getMessage());}}}
        @JavascriptInterface public String saveChunk(String b64){synchronized(saveLock){if(saveStream==null)return "ERR:no-save";try{saveStream.write(Base64.decode(b64==null?"":b64,Base64.DEFAULT));return "";}catch(Throwable e){return "ERR:"+e.getClass().getSimpleName();}}}
        @JavascriptInterface public String saveEnd(){synchronized(saveLock){try{if(saveStream!=null)saveStream.flush();closeSave(true);return "";}catch(Throwable e){closeSave(false);return "ERR:"+e.getClass().getSimpleName();}}}
        private void closeSave(boolean commit){try{if(saveStream!=null)saveStream.close();}catch(Throwable ignored){}saveStream=null;if(Build.VERSION.SDK_INT>=29&&saveUri!=null)try{if(commit&&savePending){ContentValues v=new ContentValues();v.put(MediaStore.MediaColumns.IS_PENDING,0);a.getContentResolver().update(saveUri,v,null,null);}else if(!commit)a.getContentResolver().delete(saveUri,null,null);}catch(Throwable ignored){}saveUri=null;savePending=false;}
        void releaseAll(){try{micStop();}catch(Throwable ignored){}synchronized(saveLock){closeSave(false);}}
    }
}
