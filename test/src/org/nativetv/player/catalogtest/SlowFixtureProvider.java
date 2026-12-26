package org.nativetv.player.catalogtest;
import android.content.*;
import android.content.res.AssetFileDescriptor;
import android.database.Cursor;
import android.net.Uri;
import android.os.*;
import java.io.*;
public final class SlowFixtureProvider extends ContentProvider{
 private static final java.util.concurrent.atomic.AtomicBoolean allowRetry=new java.util.concurrent.atomic.AtomicBoolean();
 public boolean onCreate(){return true;}
 public String getType(Uri uri){return "video/mp4";}
 public Cursor query(Uri uri,String[] p,String s,String[] a,String o){return null;}
 public Uri insert(Uri u,ContentValues v){return null;}
 public int delete(Uri u,String s,String[] a){return 0;}
 public int update(Uri u,ContentValues v,String s,String[] a){return 0;}
 @Override public AssetFileDescriptor openAssetFile(Uri u,String mode)throws FileNotFoundException{
     if("/worker-block".equals(u.getPath())){SystemClock.sleep(35000);throw new FileNotFoundException("synthetic worker native setup blocked");}
     if("/timeout-retry".equals(u.getPath())){
         android.util.Log.i("SlowFixtureProvider","timeout-retry permitted="+allowRetry.get()+" at "+SystemClock.uptimeMillis());
         if(!allowRetry.get()){SystemClock.sleep(28000);throw new FileNotFoundException("synthetic first-frame hold");}
     }
     if("/caption-fixture".equals(u.getPath()))try{return getContext().getAssets().openFd("caption-fixture.mp4");}catch(IOException e){throw new FileNotFoundException(e.toString());}
     if("/edge4x3".equals(u.getPath())||"/timeout-retry".equals(u.getPath()))try{return getContext().getAssets().openFd("edge-4x3.mp4");}catch(IOException e){throw new FileNotFoundException(e.toString());}
     return super.openAssetFile(u,mode);
 }
 @Override public Bundle call(String method,String arg,Bundle extras){if("allow-retry".equals(method)){allowRetry.set(true);return new Bundle();}return super.call(method,arg,extras);}
 public ParcelFileDescriptor openFile(Uri u,String m)throws FileNotFoundException{SystemClock.sleep(4500);throw new FileNotFoundException("synthetic stalled input");}
}
