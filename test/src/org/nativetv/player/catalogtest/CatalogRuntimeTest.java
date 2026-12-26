package org.nativetv.player.catalogtest;
import android.app.*;
import android.content.Intent;
import android.os.*;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.TextView;
import org.nativetv.player.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.lang.reflect.Field;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
public class CatalogRuntimeTest extends Instrumentation {
    @Override public void onCreate(Bundle b){super.onCreate(b);start();}
    Object field(Object o,String n){try{Field f=o.getClass().getDeclaredField(n);f.setAccessible(true);return f.get(o);}catch(Exception e){throw new RuntimeException(e);}}
    void setField(Object o,String n,Object value){try{Field f=o.getClass().getDeclaredField(n);f.setAccessible(true);f.set(o,value);}catch(Exception e){throw new RuntimeException(e);}}
    void syntheticStartupFixture(Activity a,List<Playlist.Entry> catalog){
        // Test-only injection after real Activity recreation: the production startup gate
        // sees only local generated fixture metadata, never an external protected stream.
        invoke(a,"replaceCatalog",new Class<?>[]{List.class,String.class},catalog,"Synthetic startup catalog");
        runOnMainSync(()->{setField(a,"startupReady",false);setField(a,"resumePending",true);});
        invoke(a,"finishStartupCatalog",new Class<?>[0]);
    }
    Object uiField(Object a,String n){AtomicReference<Object> v=new AtomicReference<>();runOnMainSync(()->v.set(field(a,n)));return v.get();}
    void check(boolean b,String note){if(!b)throw new AssertionError(note);Bundle out=new Bundle();out.putString("stream","PASS "+note+"\n");sendStatus(0,out);}
    Activity launch(){Intent i=new Intent(Intent.ACTION_MAIN);i.setClassName("org.nativetv.player","org.nativetv.player.PlayerActivity");i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);Activity a=startActivitySync(i);waitForIdleSync();return a;}
    List<Playlist.Entry> rows(Activity a){AtomicReference<List<Playlist.Entry>> v=new AtomicReference<>();runOnMainSync(()->v.set(new ArrayList<>((List<Playlist.Entry>)field(a,"entries"))));return v.get();}
    String state(Activity a){AtomicReference<String> v=new AtomicReference<>();runOnMainSync(()->v.set(((TextView)field(a,"state")).getText().toString()));return v.get();}
    void write(File f,String text)throws IOException{try(FileOutputStream out=new FileOutputStream(f)){out.write(text.getBytes(StandardCharsets.UTF_8));}}
    void invoke(Activity a,String method,Class<?>[] types,Object... args){
        runOnMainSync(()->{try{java.lang.reflect.Method m=a.getClass().getDeclaredMethod(method,types);m.setAccessible(true);m.invoke(a,args);}catch(Exception e){throw new RuntimeException(e);}});
    }
    void refresh(Activity a)throws Exception{
        sendKeyDownUpSync(KeyEvent.KEYCODE_MENU);waitForIdleSync();
        for(int i=0;i<20&&uiField(a,"menuDialog")==null;i++)SystemClock.sleep(100);
        AlertDialog d=(AlertDialog)uiField(a,"menuDialog");
        check(d!=null&&d.isShowing(),"physical Menu opens native dialog");
        AtomicReference<Boolean> first=new AtomicReference<>(false);
        runOnMainSync(()->first.set(d.getListView().getSelectedItemPosition()==0&&d.getListView().hasFocus()));
        check(first.get(),"refresh action is first and remote-focused");
        sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER);waitForIdleSync();
        for(int i=0;i<100;i++){
            String s=state(a);if((s.startsWith("Refreshed")||s.startsWith("Refresh failed"))&&!((Boolean)uiField(a,"refreshRunning"))&&uiField(a,"menuDialog")==null)return;
            SystemClock.sleep(150);
        }
        throw new AssertionError("physical Menu OK refresh result timeout");
    }
    void menuChoice(Activity a,int position)throws Exception{
        sendKeyDownUpSync(KeyEvent.KEYCODE_MENU);waitForIdleSync();for(int i=0;i<20&&uiField(a,"menuDialog")==null;i++)SystemClock.sleep(100);
        check(uiField(a,"menuDialog")!=null,"physical Menu opens favorites actions");
        for(int i=0;i<position;i++)sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_DOWN);waitForIdleSync();
        AlertDialog d=(AlertDialog)uiField(a,"menuDialog");AtomicReference<Integer> selected=new AtomicReference<>(-1);
        runOnMainSync(()->selected.set(d.getListView().getSelectedItemPosition()));check(selected.get()==position,"physical menu DPAD reaches action "+position);
        sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER);waitForIdleSync();
    }
    void categoryChoice(Activity a,String target)throws Exception{
        menuChoice(a,5);AlertDialog d=(AlertDialog)uiField(a,"categoryDialog");check(d!=null,"physical Menu opens categories");
        AtomicReference<Integer> wanted=new AtomicReference<>(-1),cur=new AtomicReference<>(-1);runOnMainSync(()->{android.widget.ListView l=d.getListView();for(int i=0;i<l.getAdapter().getCount();i++)if(l.getAdapter().getItem(i).toString().startsWith(target+" ("))wanted.set(i);cur.set(l.getSelectedItemPosition());});
        check(wanted.get()>=0,"dynamic category shown: "+target);
        for(int i=cur.get();i<wanted.get();i++)sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_DOWN);
        for(int i=cur.get();i>wanted.get();i--)sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_UP);
        waitForIdleSync();runOnMainSync(()->cur.set(d.getListView().getSelectedItemPosition()));check(cur.get().equals(wanted.get()),"physical category DPAD selects "+target);
        sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER);waitForIdleSync();
    }
    int[] rowVisual(Activity a,int pos){
        AtomicReference<int[]> out=new AtomicReference<>();runOnMainSync(()->{android.widget.ListView l=(android.widget.ListView)field(a,"list");int f=l.getFirstVisiblePosition();android.view.View v=l.getChildAt(pos-f);if(v==null||pos<f){out.set(new int[]{f,-1,-1,0});return;}int[] xy=new int[2];v.getLocationOnScreen(xy);int color=((android.graphics.drawable.ColorDrawable)v.getBackground()).getColor();out.set(new int[]{f,xy[1],v.getHeight(),color});});return out.get();
    }
    int[] rect(Activity a,String name){
        AtomicReference<int[]> out=new AtomicReference<>();runOnMainSync(()->{android.view.View v=(android.view.View)field(a,name);int[] xy=new int[2];v.getLocationOnScreen(xy);out.set(new int[]{xy[0],xy[1],v.getWidth(),v.getHeight()});});return out.get();
    }
    void verifyFit(Activity a,int percent,int sourceW,int sourceH,String phase){
        waitForIdleSync();int[] r=rect(a,"root"),v=rect(a,"surface"),b=rect(a,"videoBox");
        int mx=Math.round(r[2]*percent/100f),my=Math.round(r[3]*percent/100f);
        check(b[0]==r[0]+mx&&b[1]==r[1]+my&&b[0]+b[2]<=r[0]+r[2]-mx&&b[1]+b[3]==r[1]+r[3]-my,phase+" safe area on every edge");
        check(v[0]>=b[0]&&v[1]>=b[1]&&v[0]+v[2]<=b[0]+b[2]&&v[1]+v[3]<=b[1]+b[3]&&Math.abs(v[2]*(double)sourceH/sourceW-v[3])<=2.0,phase+" source aspect preserved without crop");
        if(!(Boolean)uiField(a,"hidden")){int[] panel=rect(a,"panel");check(panel[0]>=r[0]+mx&&panel[1]==r[1]+my&&panel[0]+panel[2]==r[0]+r[2]-mx&&panel[1]+panel[3]==r[1]+r[3]-my,phase+" native list is inside same TV-safe area");}
    }
    void shot(Activity a,String filename)throws Exception{
        android.graphics.Bitmap bitmap=getUiAutomation().takeScreenshot();check(bitmap!=null,"captured actual synthetic video screen "+filename);
        try(FileOutputStream out=new FileOutputStream(new File(a.getExternalFilesDir(null),filename))){bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,out);}finally{bitmap.recycle();}
    }
    String captionText(Activity a){AtomicReference<String> out=new AtomicReference<>("");runOnMainSync(()->{TextView t=(TextView)field(a,"captionView");out.set(t.getVisibility()==android.view.View.VISIBLE?t.getText().toString():"");});return out.get();}
    void waitRendered(Activity a)throws Exception{for(int i=0;i<110&&(!(Boolean)uiField(a,"rendered")||!playing(a));i++)SystemClock.sleep(250);check((Boolean)uiField(a,"rendered")&&playing(a),"actual selected synthetic channel renders");}
    void waitCaption(Activity a,String expected)throws Exception{for(int i=0;i<100&&!captionText(a).contains(expected);i++)SystemClock.sleep(200);check(captionText(a).contains(expected),"actual publisher-like synthetic cue displayed: "+expected+"; actual="+captionText(a)+" state="+state(a));}
    AlertDialog openCaptionMenu(Activity a)throws Exception{menuChoice(a,9);for(int i=0;i<40&&uiField(a,"captionDialog")==null;i++)SystemClock.sleep(150);AlertDialog d=(AlertDialog)uiField(a,"captionDialog");check(d!=null,"physical Menu opens publisher subtitle picker");return d;}
    int visibleRows(Activity a){AtomicReference<Integer> n=new AtomicReference<>(0);runOnMainSync(()->{android.widget.ListView l=(android.widget.ListView)field(a,"list");int count=0;for(int i=0;i<l.getChildCount();i++){android.view.View row=l.getChildAt(i);if(row.getTop()>=0&&row.getBottom()<=l.getHeight())count++;}n.set(count);});return n.get();}
    boolean playing(Activity a){
        AtomicReference<Boolean> b=new AtomicReference<>(false);
        runOnMainSync(()->{try{android.media.MediaPlayer p=(android.media.MediaPlayer)field(a,"player");b.set(p!=null&&p.isPlaying());}catch(Exception ignored){}});
        return b.get();
    }
    @Override public void onStart(){
        Bundle done=new Bundle();Activity a=null;
        try{
            a=launch();java.security.MessageDigest apkDigest=java.security.MessageDigest.getInstance("SHA-256");try(InputStream in=new FileInputStream(a.getApplicationInfo().sourceDir)){byte[] bytes=new byte[8192];int n;while((n=in.read(bytes))>=0)if(n>0)apkDigest.update(bytes,0,n);}StringBuilder hex=new StringBuilder();for(byte v:apkDigest.digest())hex.append(String.format(java.util.Locale.ROOT,"%02x",v&255));check(hex.toString().equals("EXPECTED_APK_SHA256"),"installed exact signed APK SHA256 "+hex);check(rows(a).size()==1&&rows(a).get(0).sample,"exact candidate APK contains only local silent demo");
            check(((Integer)uiField(a,"starts"))==0&&uiField(a,"activeJob")==null,"first launch does not open media");
            shot(a,"public-first-launch.png");
            sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER);waitRendered(a);
            check(((Playlist.Entry)uiField(a,"current")).sample,"first launch physical OK plays only local silent synthetic demo");
            shot(a,"public-local-demo.png");
            final Activity firstLaunchDemo=a;runOnMainSync(firstLaunchDemo::finish);waitForIdleSync();a=launch();
            check(uiField(a,"activeJob")==null&&((Integer)uiField(a,"starts"))==0,"demo never becomes auto-resume program");
            CatalogStore catalog=new CatalogStore(a);File f=catalog.externalFile();
            check(f.getName().equals("channels.m3u")&&f.getParentFile().equals(a.getExternalFilesDir(null)),"app-specific external path with no storage permission");
            if(f.exists()&&!f.delete())throw new IOException("fixture old file");
            refresh(a);check(state(a).startsWith("Refresh failed")&&rows(a).size()==1,"missing file leaves built-in list intact");
            String valid="#EXTM3U\n#EXTINF:-1,Fixture A\nhttps://example.invalid/a.m3u8\n#EXTINF:-1,Fixture B\nhttps://example.invalid/b.m3u8\n#EXTINF:-1,Fixture C\nhttps://example.invalid/c.m3u8\n";
            write(f,valid);refresh(a);check(rows(a).size()==3&&"Fixture A".equals(rows(a).get(0).title),"valid external file replaces list without APK update");
            check(catalog.lastGood().size()==3&&"Fixture C".equals(catalog.lastGood().get(2).title),"validated catalog persisted as last-good");
            check(uiField(a,"player")==null&&((Integer)uiField(a,"starts"))==0,"refresh performs no autoplay or media open");
            write(f,"#EXTM3U\n#EXTINF:-1,Invalid\nhttp://example.invalid/not-allowed\n");refresh(a);
            check(state(a).startsWith("Refresh failed")&&rows(a).size()==3&&catalog.lastGood().size()==3,"invalid scheme rolls back UI and cache");
            write(f,"#EXTM3U\n#EXTINF:-1,One\nhttps://example.invalid/dup.m3u8\n#EXTINF:-1,Duplicate\nhttps://example.invalid/dup.m3u8\n");refresh(a);
            check(state(a).startsWith("Refresh failed")&&rows(a).size()==3,"duplicate/malformed catalog retains last-good");
            if(!f.delete())throw new IOException("fixture cleanup");
            refresh(a);check(state(a).startsWith("Refresh failed")&&rows(a).size()==3,"missing refresh after valid catalog retains last-good");
            final Activity old=a;runOnMainSync(old::finish);waitForIdleSync();SystemClock.sleep(300);a=launch();
            check(rows(a).size()==3&&"Fixture A".equals(rows(a).get(0).title),"relaunch restores last-good rather than default");
            check(uiField(a,"player")==null&&((Integer)uiField(a,"starts"))==0,"relaunch has no autoplay");

            // Real physical input against the production Activity's explicit key dispatch.
            sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_DOWN);waitForIdleSync();
            check(((Integer)uiField(a,"browseIndex"))==1,"physical DPAD down selects next native row");
            int[] a0=rowVisual(a,0),a1=rowVisual(a,1);
            check(a0[0]==0&&a0[1]>=0&&a1[1]>a0[1]&&a1[3]==0xFF23667C&&a0[3]!=0xFF23667C,"visible blue highlight actually moves from first to second row; no viewport jump");
            sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_UP);waitForIdleSync();
            check(((Integer)uiField(a,"browseIndex"))==0&&((Integer)uiField(a,"starts"))==0,"physical DPAD up returns without playback");
            invoke(a,"selectEntry",new Class<?>[]{Playlist.Entry.class,int.class},Playlist.sample(),-1);
            for(int i=0;i<100&&!playing(a);i++)SystemClock.sleep(300);
            check(playing(a),"actual local silent sample plays");
            Object original=uiField(a,"player");
            sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_DOWN);sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_DOWN);waitForIdleSync();
            check(((Integer)uiField(a,"browseIndex"))==2&&playing(a)&&uiField(a,"player")==original,"explicit D-pad down while playing preserves same renderer");
            int[] a2=rowVisual(a,2);check(a2[0]==0&&a2[1]>a1[1]&&a2[3]==0xFF23667C,"while playing blue highlight follows third row in viewport");
            sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_UP);waitForIdleSync();
            check(((Integer)uiField(a,"browseIndex"))==1&&playing(a)&&uiField(a,"player")==original,"explicit D-pad up while playing preserves same renderer");
            check(((Integer)uiField(a,"starts"))==1,"browsing never invokes channel playback");
            invoke(a,"togglePanel",new Class<?>[0]);waitForIdleSync();
            check((Boolean)uiField(a,"hidden"),"fullscreen list hidden");
            for(int i=0;i<40&&!(Boolean)uiField(a,"rendered");i++)SystemClock.sleep(100);waitForIdleSync();
            check(((TextView)uiField(a,"channelBadge")).getVisibility()==android.view.View.VISIBLE&&((TextView)uiField(a,"channelBadge")).getText().toString().equals(Playlist.sample().title),"fullscreen badge identifies actual playing sample, not highlighted channel");
            int[] badge=rect(a,"channelBadge"),vbox=rect(a,"videoBox");
            check(badge[0]>=vbox[0]+vbox[2]/2&&badge[0]+badge[2]<=vbox[0]+vbox[2]&&badge[1]>=vbox[1]&&badge[1]+badge[3]<vbox[1]+vbox[3]/3,"actual badge inside safe top-right, away from bottom captions");
            int width=((android.view.View)uiField(a,"videoBox")).getWidth();
            sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_DOWN);waitForIdleSync();
            check(!(Boolean)uiField(a,"hidden")&&((Integer)uiField(a,"browseIndex"))==2&&playing(a)&&uiField(a,"player")==original,"fullscreen physical DPAD down reveals overlay without switching");
            check(rowVisual(a,2)[3]==0xFF23667C&&rowVisual(a,0)[3]!=0xFF23667C,"fullscreen overlay visual highlight matches selected row");
            check(((TextView)uiField(a,"channelBadge")).getVisibility()==android.view.View.GONE,"overlay hides redundant badge while channel list visible");
            check(((android.view.View)uiField(a,"videoBox")).getWidth()==width,"overlay preserves fullscreen video width");
            sendKeyDownUpSync(KeyEvent.KEYCODE_BACK);waitForIdleSync();
            check((Boolean)uiField(a,"hidden")&&playing(a)&&uiField(a,"player")==original,"Back closes overlay without stopping playback");
            verifyFit(a,3,1280,720,"default 3% fullscreen 16:9");
            check(((TextView)uiField(a,"channelBadge")).getVisibility()==android.view.View.VISIBLE&&((TextView)uiField(a,"channelBadge")).getText().toString().equals(Playlist.sample().title),"Back restores badge for same actual playback");
            for(int i=0;i<40&&!(Boolean)uiField(a,"rendered");i++)SystemClock.sleep(150);
            shot(a,"fit16x9.png");
            menuChoice(a,3);check(uiField(a,"fitDialog")!=null,"physical Menu opens TV screen fit dialog");
            sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_DOWN);sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER);waitForIdleSync();
            check((Integer)uiField(a,"safePercent")==5&&playing(a)&&uiField(a,"player")==original,"physical remote chooses 5% without restarting current video");
            verifyFit(a,5,1280,720,"5% fullscreen 16:9");
            menuChoice(a,3);sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_UP);sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_UP);sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER);waitForIdleSync();
            check((Integer)uiField(a,"safePercent")==0&&playing(a)&&uiField(a,"player")==original,"original 0% setting is reversible without restarting video");
            verifyFit(a,0,1280,720,"0% original fullscreen 16:9");
            invoke(a,"setSafePercent",new Class<?>[]{int.class},3);waitForIdleSync();

            List<Playlist.Entry> slow=new ArrayList<>();
            slow.add(new Playlist.Entry("Slow fixture","content://org.nativetv.player.catalogtest.slow/stall",false));
            slow.add(new Playlist.Entry("Good fixture A",Playlist.sample().uri,true));
            slow.add(new Playlist.Entry("Good fixture B",Playlist.sample().uri,true));
            invoke(a,"replaceCatalog",new Class<?>[]{List.class,String.class},slow,"Lifecycle fixture");
            sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_UP);waitForIdleSync();
            check(!(Boolean)uiField(a,"hidden")&&((Integer)uiField(a,"browseIndex"))==0,"fullscreen physical DPAD up opens overlay at first row");
            sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER);
            SystemClock.sleep(200);
            long inputStart=SystemClock.uptimeMillis();
            sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_DOWN);sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER);
            sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_DOWN);sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER);waitForIdleSync();
            check(SystemClock.uptimeMillis()-inputStart<4000,"physical keys stay responsive during stalled source setup");
            check(((Playlist.Entry)uiField(a,"current")).title.equals("Good fixture B"),"rapid confirmed selection chooses latest channel");
            for(int i=0;i<100&&!playing(a);i++)SystemClock.sleep(250);
            check(playing(a),"latest silent sample starts after stalled source; state="+state(a));
            SystemClock.sleep(5500);
            check(playing(a)&&!state(a).startsWith("Cannot"),"stale stalled callback cannot interrupt newest playback");
            check(((Integer)uiField(a,"starts"))==4,"one playback request per confirmed selection");
            sendKeyDownUpSync(KeyEvent.KEYCODE_BACK);waitForIdleSync();
            check((Boolean)uiField(a,"hidden")&&playing(a),"Back after channel switch keeps playback");
            check(true,"TV_LIFECYCLE_TEST_PASS");
            Playlist.Entry four=new Playlist.Entry("Synthetic 4:3","content://org.nativetv.player.catalogtest.slow/edge4x3",false);
            invoke(a,"selectEntry",new Class<?>[]{Playlist.Entry.class,int.class},four,-1);
            for(int i=0;i<120&&(!playing(a)||(Integer)uiField(a,"videoWidth")!=640||(Integer)uiField(a,"videoHeight")!=480);i++)SystemClock.sleep(250);
            check(playing(a)&&(Integer)uiField(a,"videoWidth")==640&&(Integer)uiField(a,"videoHeight")==480,"actual silent 4:3 sample decodes 640x480");
            verifyFit(a,3,640,480,"3% fullscreen 4:3");
            for(int i=0;i<40&&!(Boolean)uiField(a,"rendered");i++)SystemClock.sleep(150);
            shot(a,"fit4x3.png");
            Object fourPlayer=uiField(a,"player");sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_DOWN);waitForIdleSync();
            verifyFit(a,3,640,480,"3% 4:3 overlay");
            check(uiField(a,"player")==fourPlayer&&playing(a),"4:3 overlay leaves playback untouched");
            sendKeyDownUpSync(KeyEvent.KEYCODE_BACK);waitForIdleSync();check((Boolean)uiField(a,"hidden")&&playing(a),"4:3 Back hides overlay only");
            check(true,"TV_SAFE_FIT_PASS");
            check((Integer)uiField(a,"firstFrameSeconds")==20,"production first-frame default is 20 seconds");
            menuChoice(a,4);check(uiField(a,"timeoutDialog")!=null,"physical Menu opens playback timeout");
            sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_UP);sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER);waitForIdleSync();
            check((Integer)uiField(a,"firstFrameSeconds")==15,"physical remote selects 15 second first-frame deadline");
            List<Playlist.Entry> timeoutRows=new ArrayList<>();
            Playlist.Entry held=new Playlist.Entry("Synthetic timeout channel","content://org.nativetv.player.catalogtest.slow/timeout-retry",false);
            timeoutRows.add(held);timeoutRows.add(Playlist.sample());
            invoke(a,"replaceCatalog",new Class<?>[]{List.class,String.class},timeoutRows,"Timeout fixture");
            sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_UP);waitForIdleSync();
            check((Integer)uiField(a,"browseIndex")==0&&!(Boolean)uiField(a,"hidden"),"actual held fixture selected by fullscreen physical UP");
            long startedAt=SystemClock.uptimeMillis();sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER);waitForIdleSync();
            check(((Playlist.Entry)uiField(a,"current")).uri.equals(held.uri)&&uiField(a,"activeJob")!=null&&!(Boolean)uiField(a,"rendered"),"actual held source starts new unrendered generation: "+state(a));
            for(int i=0;i<140&&!state(a).startsWith("Playback timeout")&&!state(a).startsWith("Cannot");i++)SystemClock.sleep(250);
            long waited=SystemClock.uptimeMillis()-startedAt;
            check(state(a).startsWith("Playback timeout")&&uiField(a,"activeJob")==null,"actual synthetic source deadline expires and cancels current generation at "+waited+" ms; state="+state(a)+" active="+(uiField(a,"activeJob")!=null)+" rendered="+uiField(a,"rendered")+" paused="+uiField(a,"paused"));
            check(waited>=14500&&waited<20000,"actual timeout within configured 15s window: "+waited+" ms");
            int[] grayRow=rowVisual(a,0);
            check(grayRow[3]==0xFF46525E,"selected failed channel has actual gray row background, not blue");
            AtomicReference<String> failedText=new AtomicReference<>();final Activity timed=a;runOnMainSync(()->{android.widget.ListView l=(android.widget.ListView)field(timed,"list");failedText.set(((TextView)l.getChildAt(0)).getText().toString());});
            check(failedText.get().contains("Playback timeout")&&((TextView)uiField(a,"summary")).getText().toString().contains("1 unavailable"),"visible timeout label and unavailable count identify failure");
            a.getContentResolver().call(android.net.Uri.parse(held.uri),"allow-retry",null,null);
            sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER);waitForIdleSync();
            for(int i=0;i<110&&(!playing(a)||!(Boolean)uiField(a,"rendered"));i++)SystemClock.sleep(250);
            check(playing(a)&&(Boolean)uiField(a,"rendered"),"same gray channel successfully retries with actual first video frame; state="+state(a));
            check(rowVisual(a,0)[3]==0xFF23667C&&((TextView)uiField(a,"summary")).getText().toString().contains("0 unavailable"),"actual recovered first frame clears gray and unavailable count");
            sendKeyDownUpSync(KeyEvent.KEYCODE_BACK);waitForIdleSync();
            check(true,"TV_FIRST_FRAME_TIMEOUT_PASS");


            // Real row geometry, highlight, favorite toggle and identity persistence through reorder.
            List<Playlist.Entry> many=new ArrayList<>();for(int i=0;i<30;i++)many.add(new Playlist.Entry("Fixture "+i,"https://example.invalid/row"+i,false,"fixture-"+i));
            invoke(a,"replaceCatalog",new Class<?>[]{List.class,String.class},many,"Favorite fixture");
            sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_DOWN);waitForIdleSync();
            int sel=(Integer)uiField(a,"browseIndex");String stable=rows(a).get(sel).identity();
            menuChoice(a,1);
            check(((Set)uiField(a,"favorites")).contains(stable),"physical Menu second action adds favorite by stable identity");
            menuChoice(a,2);
            check((Boolean)uiField(a,"favoritesOnly")&&rows(a).size()==1&&rows(a).get(0).identity().equals(stable),"physical green key shows only favorite");
            sendKeyDownUpSync(KeyEvent.KEYCODE_PROG_GREEN);waitForIdleSync();
            check(!(Boolean)uiField(a,"favoritesOnly")&&rows(a).size()==30,"physical green key restores all channels");
            for(int i=0;i<20;i++)sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_DOWN);waitForIdleSync();
            int farther=(Integer)uiField(a,"browseIndex");int[] scrolled=rowVisual(a,farther);check(farther>=20&&scrolled[0]>0&&scrolled[1]>=0&&scrolled[3]==0xFF23667C,"list scrolls only beyond viewport and selected visual row remains visible");
            Collections.reverse(many);invoke(a,"replaceCatalog",new Class<?>[]{List.class,String.class},many,"Reordered fixture");
            sendKeyDownUpSync(KeyEvent.KEYCODE_PROG_GREEN);waitForIdleSync();
            check(rows(a).size()==1&&rows(a).get(0).identity().equals(stable),"favorite follows stable ID after catalog reorder");
            String persisted="#EXTM3U\n#EXTINF:-1 tvg-id=\""+stable.substring(3)+"\",Renamed favorite\nhttps://example.invalid/newurl\n#EXTINF:-1 tvg-id=\"other\",Other\nhttps://example.invalid/other\n";
            write(f,persisted);final Activity beforeRestart=a;runOnMainSync(beforeRestart::finish);waitForIdleSync();SystemClock.sleep(300);a=launch();
            for(int i=0;i<60&&(rows(a).size()!=1||!rows(a).get(0).title.equals("Renamed favorite"));i++)SystemClock.sleep(200);
            check(rows(a).size()==1&&rows(a).get(0).title.equals("Renamed favorite")&&(Boolean)uiField(a,"favoritesOnly"),"launch picks changed app-specific M3U and restores favorite filter");
            check(rows(a).get(0).identity().equals(stable),"favorite persists across activity recreation, URL and title change under tvg-id");
            sendKeyDownUpSync(KeyEvent.KEYCODE_PROG_RED);waitForIdleSync();
            check(rows(a).isEmpty(),"favorite removal updates filtered list");
            check(true,"TV_VISUAL_FAVORITES_PASS");
            sendKeyDownUpSync(KeyEvent.KEYCODE_PROG_GREEN);waitForIdleSync();
            String groups="#EXTM3U\n#EXTINF:-1 group-title=\"News\",News example\nhttps://example.invalid/news\n#EXTINF:-1 group-title=\"Business\",Business example\nhttps://example.invalid/biz\n#EXTINF:-1 group-title=\"sports\",Sports example\nhttps://example.invalid/sport\n#EXTINF:-1 group-title=\"Taiwan\",Taiwan example\nhttps://example.invalid/taiwan\n#EXTINF:-1 group-title=\"News, Local\",Local example\nhttps://example.invalid/local\n";
            write(f,groups);refresh(a);check(rows(a).size()==5&&rows(a).get(0).group.equals("News")&&rows(a).get(2).group.equals("Sports")&&rows(a).get(4).group.equals("News, Local"),"actual M3U group metadata parsed and case normalized, quoted comma retained");
            invoke(a,"selectEntry",new Class<?>[]{Playlist.Entry.class,int.class},Playlist.sample(),-1);
            for(int i=0;i<110&&!playing(a);i++)SystemClock.sleep(250);check(playing(a),"synthetic playback active for category switching");
            Object catPlayer=uiField(a,"player");int catStarts=(Integer)uiField(a,"starts");
            categoryChoice(a,"Sports");check(rows(a).size()==1&&rows(a).get(0).group.equals("Sports")&&playing(a)&&uiField(a,"player")==catPlayer&&(Integer)uiField(a,"starts")==catStarts,"physical Sports filter changes directory only, playback untouched");
            String changed=groups+"#EXTINF:-1 group-title=\"Sports\",Extra sports\nhttps://example.invalid/sport2\n";write(f,changed);refresh(a);
            check(rows(a).size()==2&&((String)uiField(a,"categoryFilter")).equals("Sports")&&playing(a)&&uiField(a,"player")==catPlayer,"external M3U refresh preserves active category and playback, adds new channel");
            final Activity beforeCategoryRestart=a;runOnMainSync(beforeCategoryRestart::finish);waitForIdleSync();SystemClock.sleep(300);a=launch();
            for(int i=0;i<60&&rows(a).size()!=2;i++)SystemClock.sleep(200);
            check(rows(a).size()==2&&((String)uiField(a,"categoryFilter")).equals("Sports"),"selected category persists across activity recreation");
            categoryChoice(a,"Taiwan");check(rows(a).size()==1&&rows(a).get(0).group.equals("Taiwan"),"newly introduced Taiwan category is dynamically accessible");
            categoryChoice(a,"All channels");check(rows(a).size()==6,"All channels restores entire new catalog, no rebuild");
            check(true,"TV_CATEGORY_FILTER_PASS");
            check((Boolean)uiField(a,"resumeEnabled"),"resume last channel is enabled by default");
            Playlist.Entry resumeRow=new Playlist.Entry("Synthetic resume original","content://org.nativetv.player.catalogtest.slow/edge4x3",false,"resume-fixture","Sports");
            List<Playlist.Entry> resumeCatalog=new ArrayList<>();resumeCatalog.add(resumeRow);resumeCatalog.add(Playlist.sample());
            invoke(a,"replaceCatalog",new Class<?>[]{List.class,String.class},resumeCatalog,"Resume fixture");
            invoke(a,"selectEntry",new Class<?>[]{Playlist.Entry.class,int.class},resumeRow,0);
            for(int i=0;i<100&&!(Boolean)uiField(a,"rendered");i++)SystemClock.sleep(250);
            check((Boolean)uiField(a,"rendered")&&resumeRow.identity().equals(a.getPreferences(0).getString("last-rendered-channel",null)),"actual rendered first frame records stable last-channel identity");
            final Activity initialResume=a;runOnMainSync(initialResume::finish);waitForIdleSync();SystemClock.sleep(300);a=launch();
            for(int i=0;i<80&&!(Boolean)uiField(a,"startupReady");i++)SystemClock.sleep(200);
            check((Integer)uiField(a,"starts")==0&&uiField(a,"current")==null,"real launch with removed last channel does not autoplay or reconstruct missing URI");
            refresh(a);check((Integer)uiField(a,"starts")==0,"manual catalog refresh never autoplays");
            Playlist.Entry renamedResume=new Playlist.Entry("Synthetic resume renamed","content://org.nativetv.player.catalogtest.slow/edge4x3",false,"resume-fixture","Taiwan");
            List<Playlist.Entry> reordered=new ArrayList<>();reordered.add(Playlist.sample());reordered.add(renamedResume);
            syntheticStartupFixture(a,reordered);
            for(int i=0;i<100&&!(Boolean)uiField(a,"rendered");i++)SystemClock.sleep(250);
            check((Integer)uiField(a,"starts")==1&&(Boolean)uiField(a,"rendered")&&((Playlist.Entry)uiField(a,"current")).title.equals("Synthetic resume renamed"),"production startup gate on actual recreated Activity resumes matching renamed/reordered silent fixture by stable identity");
            check(a.getPreferences(0).getString("resume-blocked-channel",null)==null,"successful resumed first frame clears durable replay guard");
            Playlist.Entry failedResume=new Playlist.Entry("Synthetic resume failed","content://org.nativetv.player.catalogtest.slow/stall",false,"resume-fixture","Taiwan");
            List<Playlist.Entry> failedList=new ArrayList<>();failedList.add(failedResume);
            invoke(a,"replaceCatalog",new Class<?>[]{List.class,String.class},failedList,"Failure fixture");invoke(a,"selectEntry",new Class<?>[]{Playlist.Entry.class,int.class},failedResume,0);
            for(int i=0;i<100&&uiField(a,"activeJob")!=null;i++)SystemClock.sleep(250);
            check(uiField(a,"activeJob")==null&&resumeRow.identity().equals(a.getPreferences(0).getString("last-rendered-channel",null))&&resumeRow.identity().equals(a.getPreferences(0).getString("resume-blocked-channel",null)),"failed rerender preserves last success and blocks repeating source");
            final Activity failedActivity=a;runOnMainSync(failedActivity::finish);waitForIdleSync();SystemClock.sleep(300);a=launch();
            for(int i=0;i<80&&!(Boolean)uiField(a,"startupReady");i++)SystemClock.sleep(200);
            syntheticStartupFixture(a,reordered);SystemClock.sleep(500);
            check((Integer)uiField(a,"starts")==0&&uiField(a,"current")==null&&state(a).startsWith("Last channel needs manual retry"),"blocked last channel remains on list after real Activity recreation and startup gate");
            menuChoice(a,6);check(!(Boolean)uiField(a,"resumeEnabled"),"physical Menu disables future resume");
            final Activity disabled=a;runOnMainSync(disabled::finish);waitForIdleSync();SystemClock.sleep(300);a=launch();for(int i=0;i<80&&!(Boolean)uiField(a,"startupReady");i++)SystemClock.sleep(200);
            a.getPreferences(0).edit().remove("resume-blocked-channel").commit();
            syntheticStartupFixture(a,reordered);SystemClock.sleep(500);
            check(!(Boolean)uiField(a,"resumeEnabled")&&(Integer)uiField(a,"starts")==0,"disabled resume persists across launch and no startup playback even for available fixture");
            menuChoice(a,6);check((Boolean)uiField(a,"resumeEnabled")&&(Integer)uiField(a,"starts")==0,"enabling affects next launch only, not current list");
            check(true,"TV_RESUME_PASS");
            String desc="#EXTM3U\n#EXTINF:-1 tvg-id=\"cn1\" group-title=\"News\" tvg-description=\"美国新闻：直播、专题和访谈\",News sample\nhttps://example.invalid/news1.m3u8\n#EXTINF:-1 group-title=\"Business\" description=\"商业与金融资讯\",Business sample\nhttps://example.invalid/biz1.m3u8\n#EXTINF:-1 group-title=\"Taiwan\",Taiwan sample\nhttps://example.invalid/tw1.m3u8\n";
            List<Playlist.Entry> described=CatalogStore.validate(desc.getBytes(StandardCharsets.UTF_8));
            invoke(a,"replaceCatalog",new Class<?>[]{List.class,String.class},described,"Description fixture");
            waitForIdleSync();check(((TextView)uiField(a,"channelInfo")).getText().toString().equals("美国新闻：直播、专题和访谈"),"selected actual Chinese tvg-description shown");
            sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_DOWN);waitForIdleSync();
            check(((TextView)uiField(a,"channelInfo")).getText().toString().equals("商业与金融资讯")&&(Integer)uiField(a,"starts")==0,"physical browsing updates description attribute without playback");
            sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_DOWN);waitForIdleSync();
            check(((TextView)uiField(a,"channelInfo")).getText().toString().equals("Taiwan · Taiwan sample")&&(Integer)uiField(a,"starts")==0,"missing description uses only supplied category + name");
            String master="#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=64000,CODECS=\"mp4a.40.2\"\naudio.m3u8\n#EXT-X-STREAM-INF:BANDWIDTH=500000,RESOLUTION=640x360,CODECS=\"avc1.4d401e,mp4a.40.2\"\nlow/index.m3u8\n#EXT-X-STREAM-INF:BANDWIDTH=2200000,RESOLUTION=1280x720,CODECS=\"avc1.64001f,mp4a.40.2\"\nhigh/index.m3u8\n";
            String masterUri="https://example.invalid/live/master.m3u8";
            HlsQuality.Choice saver=HlsQuality.select(masterUri,masterUri,master,HlsQuality.Mode.SAVER),high=HlsQuality.select(masterUri,masterUri,master,HlsQuality.Mode.QUALITY);
            check(saver.selected&&saver.advertisedBandwidth==500000&&saver.url.equals("https://example.invalid/live/low/index.m3u8")&&saver.label.contains("advertised"),"synthetic offered HLS master selects lowest actual video variant, not audio-only");
            check(high.selected&&high.advertisedBandwidth==2200000&&high.url.equals("https://example.invalid/live/high/index.m3u8"),"synthetic master Quality selects highest actual offered variant");
            check(!HlsQuality.select(masterUri,masterUri,master,HlsQuality.Mode.AUTO).selected&&HlsQuality.resolve(masterUri,HlsQuality.Mode.AUTO,new java.util.concurrent.atomic.AtomicBoolean()).url.equals(masterUri),"Auto returns original source with no metadata network lookup");
            check(!HlsQuality.select(masterUri,masterUri,master.replace("low/index.m3u8","https://other.invalid/low.m3u8"),HlsQuality.Mode.SAVER).selected,"cross-origin offered variant requires honest Auto fallback");
            check(!HlsQuality.select(masterUri,masterUri,master.replace("#EXT-X-STREAM-INF:BANDWIDTH=500000","#EXT-X-STREAM-INF:AUDIO=\"a\",BANDWIDTH=500000"),HlsQuality.Mode.SAVER).selected,"alternate-audio variant does not silently change rendition");
            check(!HlsQuality.select(masterUri,masterUri,"#EXTM3U\n#EXTINF:4,\nsegment.ts\n",HlsQuality.Mode.SAVER).selected,"media playlist without variants is Auto fallback, no segment selected");
            check(!HlsQuality.select(masterUri,masterUri,"#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=500000,RESOLUTION=640x360\nlow.m3u8\n",HlsQuality.Mode.SAVER).selected,"single video rendition remains Auto");
            try(LocalHlsFixture fixture=new LocalHlsFixture(getContext(),master)){
                HlsQuality.Choice got=HlsQuality.resolve(fixture.url("/redirect.m3u8"),HlsQuality.Mode.SAVER,new java.util.concurrent.atomic.AtomicBoolean());
                check(got.selected&&got.advertisedBandwidth==500000&&got.url.equals(fixture.url("/low/index.m3u8")),"actual local HTTPS redirected HLS master metadata selects lowest offered video URI");
                check(fixture.requests.get()==2&&fixture.nonMaster.get()==0,"actual network path fetches only master metadata and redirect, zero variant/segment requests");
                HlsQuality.Choice highest=HlsQuality.resolve(fixture.url("/master.m3u8"),HlsQuality.Mode.QUALITY,new java.util.concurrent.atomic.AtomicBoolean());
                check(highest.selected&&highest.advertisedBandwidth==2200000&&highest.url.equals(fixture.url("/high/index.m3u8"))&&fixture.requests.get()==3&&fixture.nonMaster.get()==0,"actual local HTTPS quality selection highest, no media prefetch");
                HlsQuality.resolve(fixture.url("/master.m3u8"),HlsQuality.Mode.AUTO,new java.util.concurrent.atomic.AtomicBoolean());
                check(fixture.requests.get()==3,"Auto performs no manifest request in actual local network fixture");
            }

            check(uiField(a,"qualityMode")==HlsQuality.Mode.AUTO,"Auto remains default quality");
            menuChoice(a,7);check(uiField(a,"qualityDialog")!=null,"physical Menu opens quality picker");
            sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_DOWN);sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER);waitForIdleSync();
            check(uiField(a,"qualityMode")==HlsQuality.Mode.SAVER&&(Integer)uiField(a,"starts")==0,"physical remote selects Data saver without autoplay");
            invoke(a,"selectEntry",new Class<?>[]{Playlist.Entry.class,int.class},Playlist.sample(),-1);
            for(int i=0;i<110&&!(Boolean)uiField(a,"rendered");i++)SystemClock.sleep(250);
            check(playing(a)&&((String)uiField(a,"activeQualityLabel")).startsWith("Auto"),"actual non-HLS synthetic playback retains original Auto with no invented bitrate");
            Object qualityPlayer=uiField(a,"player");int qualityStarts=(Integer)uiField(a,"starts");
            menuChoice(a,7);sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_DOWN);sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER);waitForIdleSync();
            check(uiField(a,"qualityMode")==HlsQuality.Mode.QUALITY&&uiField(a,"player")==qualityPlayer&&(Integer)uiField(a,"starts")==qualityStarts&&playing(a),"changing quality preference applies next playback, does not restart current player");
            invoke(a,"togglePanel",new Class<?>[0]);waitForIdleSync();
            check(((TextView)uiField(a,"channelBadge")).getVisibility()==android.view.View.VISIBLE,"current channel badge visible in fullscreen");
            menuChoice(a,8);check(!(Boolean)uiField(a,"badgeEnabled")&&((TextView)uiField(a,"channelBadge")).getVisibility()==android.view.View.GONE,"physical Menu toggles current-channel badge off");
            menuChoice(a,8);check((Boolean)uiField(a,"badgeEnabled")&&((TextView)uiField(a,"channelBadge")).getVisibility()==android.view.View.VISIBLE,"physical Menu restores badge without restarting playback");
            check(true,"TV_CHANNEL_BADGE_PASS");
            final Activity qprev=a;runOnMainSync(qprev::finish);waitForIdleSync();SystemClock.sleep(300);a=launch();for(int i=0;i<80&&!(Boolean)uiField(a,"startupReady");i++)SystemClock.sleep(200);
            check(uiField(a,"qualityMode")==HlsQuality.Mode.QUALITY,"quality preference persists on real activity relaunch");
            check(true,"TV_DESCRIPTION_QUALITY_PASS");
            menuChoice(a,7);sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_UP);sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_UP);sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER);waitForIdleSync();
            check(uiField(a,"qualityMode")==HlsQuality.Mode.AUTO,"reset quality to Auto before remote shortcut fixture");
            List<Playlist.Entry> shortcuts=new ArrayList<>();
            Playlist.Entry A=new Playlist.Entry("Synthetic A with captions","content://org.nativetv.player.catalogtest.slow/caption-fixture",false,"shortcut-a","Sports");
            Playlist.Entry B=new Playlist.Entry("Synthetic B","content://org.nativetv.player.catalogtest.slow/edge4x3",false,"shortcut-b","Sports");
            Playlist.Entry C=new Playlist.Entry("Synthetic C","content://org.nativetv.player.catalogtest.slow/edge4x3",false,"shortcut-c","Taiwan");
            Collections.addAll(shortcuts,A,B,C);invoke(a,"replaceCatalog",new Class<?>[]{List.class,String.class},shortcuts,"Shortcut fixture");waitForIdleSync();
            sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER);waitRendered(a);Object ap=uiField(a,"player");int ast=(Integer)uiField(a,"starts");
            check(((Playlist.Entry)uiField(a,"current")).identity().equals(A.identity()),"actual selected A playing");
            Object job=uiField(a,"activeJob");for(int i=0;i<60&&((List)field(job,"captionTracks")).size()<2;i++)SystemClock.sleep(200);
            @SuppressWarnings("unchecked") List<CaptionSupport.Track> ct=(List<CaptionSupport.Track>)field(job,"captionTracks");
            StringBuilder trackDetails=new StringBuilder();for(CaptionSupport.Track t:ct)trackDetails.append(t.label()).append(" type=").append(t.type).append("; ");
            check(CaptionSupport.preferred(ct,"en")!=null&&CaptionSupport.preferred(ct,"zh")!=null,"actual native MediaPlayer exposes English and Chinese supported tracks: "+trackDetails);
            sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_DOWN);waitForIdleSync();
            check(((Integer)uiField(a,"browseIndex"))==1&&((Playlist.Entry)uiField(a,"current")).identity().equals(A.identity()),"browse B without OK while A continues");
            sendKeyDownUpSync(KeyEvent.KEYCODE_BACK);waitForIdleSync();check((Boolean)uiField(a,"hidden"),"Back enters fullscreen for A");
            sendKeyDownUpSync(KeyEvent.KEYCODE_POUND);waitForIdleSync();
            check(((Set)uiField(a,"favorites")).contains(A.identity())&&!((Set)uiField(a,"favorites")).contains(B.identity())&&uiField(a,"player")==ap&&(Integer)uiField(a,"starts")==ast,"physical # fullscreen favorites actual A not highlighted B, same player");
            menuChoice(a,1);check(!((Set)uiField(a,"favorites")).contains(A.identity())&&!((Set)uiField(a,"favorites")).contains(B.identity())&&uiField(a,"player")==ap,"fullscreen contextual Menu removes actual A, B untouched");
            sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_UP);sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_DOWN);waitForIdleSync();
            check((Integer)uiField(a,"browseIndex")==1&&!(Boolean)uiField(a,"hidden"),"list exposes highlighted B again");
            SystemClock.sleep(300);sendKeyDownUpSync(KeyEvent.KEYCODE_POUND);waitForIdleSync();
            check(((Set)uiField(a,"favorites")).contains(B.identity())&&!((Set)uiField(a,"favorites")).contains(A.identity()),"physical # in list favorites selected B, not actual A");
            menuChoice(a,10);check(((Set)uiField(a,"favorites")).contains(A.identity())&&((Set)uiField(a,"favorites")).contains(B.identity())&&uiField(a,"player")==ap,"explicit current-playing Menu action favorites A during list browsing");
            SystemClock.sleep(300);sendKeyDownUpSync(KeyEvent.KEYCODE_POUND);waitForIdleSync();check(!((Set)uiField(a,"favorites")).contains(B.identity())&&((Set)uiField(a,"favorites")).contains(A.identity()),"list # removes B only");
            sendKeyDownUpSync(KeyEvent.KEYCODE_BACK);waitForIdleSync();
            AlertDialog captions=openCaptionMenu(a);
            int beforeDialog=(Integer)uiField(a,"starts");sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_LEFT);waitForIdleSync();check((Integer)uiField(a,"starts")==beforeDialog&&uiField(a,"player")==ap,"LEFT inside subtitle dialog does not switch channel");
            sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_DOWN);sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER);waitForIdleSync();
            waitCaption(a,"English synthetic caption");check(uiField(a,"player")==ap&&((Playlist.Entry)uiField(a,"current")).identity().equals(A.identity()),"English captions render on same actual player");
            captions=openCaptionMenu(a);sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_DOWN);sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER);waitForIdleSync();
            waitCaption(a,"合成中文字幕");check(uiField(a,"player")==ap,"Chinese publisher-like captions render without restarting video");
            int[] cap=rect(a,"captionView"),box=rect(a,"videoBox");check(cap[0]>=box[0]&&cap[0]+cap[2]<=box[0]+box[2]&&cap[1]>box[1]+box[3]/2&&cap[1]+cap[3]<=box[1]+box[3],"caption text inside TV-safe bottom area, badge remains top-right");
            captions=openCaptionMenu(a);sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_UP);sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_UP);sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER);waitForIdleSync();
            check(captionText(a).isEmpty()&&uiField(a,"player")==ap&&"off".equals(uiField(a,"captionPreference")),"physical Off clears actual subtitle overlay without restarting");
            check(CaptionSupport.webVtt("WEBVTT\n\n00:00:01.000 --> 00:00:03.000\n<b>Local WebVTT cue</b>\n".getBytes(StandardCharsets.UTF_8)).equals("Local WebVTT cue")&&CaptionSupport.webVtt(new byte[]{0,3,7}).isEmpty(),"WebVTT text parser accepts synthetic cue and rejects binary data");
            check(true,"TV_CAPTIONS_PASS");
            int starStarts=(Integer)uiField(a,"starts");SystemClock.sleep(300);sendKeyDownUpSync(KeyEvent.KEYCODE_STAR);
            for(int i=0;i<50&&!state(a).contains("unchanged stream");i++)SystemClock.sleep(120);
            check(uiField(a,"qualityMode")==HlsQuality.Mode.SAVER&&((String)uiField(a,"activeQualityLabel")).startsWith("Auto")&&uiField(a,"player")==ap&&(Integer)uiField(a,"starts")==starStarts&&((Playlist.Entry)uiField(a,"current")).identity().equals(A.identity()),"physical * cycles Data saver on actual current A, unsupported source unchanged and truthful Auto");
            SystemClock.sleep(300);sendKeyDownUpSync(KeyEvent.KEYCODE_NUMPAD_MULTIPLY);for(int i=0;i<50&&uiField(a,"qualityMode")!=HlsQuality.Mode.QUALITY;i++)SystemClock.sleep(100);
            check(uiField(a,"qualityMode")==HlsQuality.Mode.QUALITY&&uiField(a,"player")==ap,"verified NUMPAD_MULTIPLY equivalent cycles Quality without redundant restart");
            SystemClock.sleep(300);long keyTime=SystemClock.uptimeMillis();sendKeySync(new KeyEvent(keyTime,keyTime,KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_STAR,3));waitForIdleSync();
            check(uiField(a,"qualityMode")==HlsQuality.Mode.QUALITY,"held * repeat down does not toggle");
            sendKeySync(new KeyEvent(keyTime,SystemClock.uptimeMillis(),KeyEvent.ACTION_UP,KeyEvent.KEYCODE_STAR,0));waitForIdleSync();
            check(uiField(a,"qualityMode")==HlsQuality.Mode.AUTO&&uiField(a,"player")==ap,"release cycles Auto once, actual playing A retained");
            // Synthetic prior offered URI injection validates actual generation-safe reload
            // with the local source. Actual HLS choice/network path was separately exercised.
            menuChoice(a,7);sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_DOWN);sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_DOWN);sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER);waitForIdleSync();
            HlsQuality.Choice previousOffered=HlsQuality.select(masterUri,masterUri,master,HlsQuality.Mode.QUALITY);
            Object actualJob=uiField(a,"activeJob");runOnMainSync(()->setField(actualJob,"resolvedChoice",previousOffered));
            int beforeReload=(Integer)uiField(a,"starts");SystemClock.sleep(300);sendKeyDownUpSync(KeyEvent.KEYCODE_STAR);
            for(int i=0;i<100&&((Integer)uiField(a,"starts")==beforeReload||!(Boolean)uiField(a,"rendered"));i++)SystemClock.sleep(200);
            check((Integer)uiField(a,"starts")==beforeReload+1&&((Playlist.Entry)uiField(a,"current")).identity().equals(A.identity())&&uiField(a,"player")!=ap&&playing(a),"test-injected changed offered URL triggers one actual generation-safe same-channel reload");
            ap=uiField(a,"player");starStarts=(Integer)uiField(a,"starts");
            // Page through a larger list without restarting A.
            List<Playlist.Entry> pages=new ArrayList<>(shortcuts);for(int i=0;i<30;i++)pages.add(new Playlist.Entry("Page fixture "+i,"https://example.invalid/page"+i,false,"page-"+i,"General"));
            invoke(a,"replaceCatalog",new Class<?>[]{List.class,String.class},pages,"Page fixture");
            sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_UP);waitForIdleSync();
            int pageStart=(Integer)uiField(a,"browseIndex"),pageSize=visibleRows(a);check(pageSize>1,"actual list has multiple fully visible rows");
            SystemClock.sleep(300);sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_RIGHT);waitForIdleSync();
            check((Integer)uiField(a,"browseIndex")==Math.min(pages.size()-1,pageStart+pageSize)&&uiField(a,"player")==ap&&(Integer)uiField(a,"starts")==starStarts,"physical RIGHT with list open pages by actual visible rows without switching");
            int pageBack=(Integer)uiField(a,"browseIndex"),sizeBack=visibleRows(a);SystemClock.sleep(300);sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_LEFT);waitForIdleSync();
            check((Integer)uiField(a,"browseIndex")==Math.max(0,pageBack-sizeBack)&&uiField(a,"player")==ap,"physical LEFT with list open pages backward without switching");
            sendKeyDownUpSync(KeyEvent.KEYCODE_BACK);waitForIdleSync();check((Boolean)uiField(a,"hidden"),"Back returns fullscreen after page browsing");
            // Real refresh of local synthetic metadata while A plays; status auto-dismisses.
            write(f,"#EXTM3U\n#EXTINF:-1,Transient fixture\nhttps://example.invalid/transient\n");
            refresh(a);check(state(a).startsWith("Refreshed")&&((TextView)uiField(a,"state")).getVisibility()==android.view.View.VISIBLE&&uiField(a,"player")==ap,"actual fullscreen refresh displays transient status without restarting player");
            SystemClock.sleep(3500);waitForIdleSync();
            check(((TextView)uiField(a,"state")).getVisibility()==android.view.View.GONE&&uiField(a,"player")==ap,"actual fullscreen refresh banner auto-hides after 3 seconds, same player");
            invoke(a,"transientState",new Class<?>[]{String.class},"Synthetic success");SystemClock.sleep(300);
            invoke(a,"setState",new Class<?>[]{String.class},"Cannot play synthetic newer error");SystemClock.sleep(3400);
            check(((TextView)uiField(a,"state")).getVisibility()==android.view.View.VISIBLE&&state(a).startsWith("Cannot play synthetic"),"older transient timer does not hide newer actionable error");
            invoke(a,"replaceCatalog",new Class<?>[]{List.class,String.class},shortcuts,"Restore shortcuts");waitForIdleSync();
            SystemClock.sleep(300);sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_RIGHT);waitRendered(a);
            check(((Playlist.Entry)uiField(a,"current")).identity().equals(B.identity()),"fullscreen RIGHT switches actual A→B, not highlighted row");
            Object bp=uiField(a,"player");captions=openCaptionMenu(a);sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_DOWN);sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER);waitForIdleSync();SystemClock.sleep(300);
            check(captionText(a).isEmpty()&&uiField(a,"player")==bp&&state(a).contains("not available"),"no-track current B reports requested source captions unavailable, no fabricated text");
            captions=openCaptionMenu(a);sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_UP);sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER);waitForIdleSync();
            SystemClock.sleep(300);sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_RIGHT);waitRendered(a);check(((Playlist.Entry)uiField(a,"current")).identity().equals(C.identity()),"fullscreen RIGHT B→C in all catalog");
            SystemClock.sleep(300);sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_LEFT);waitRendered(a);check(((Playlist.Entry)uiField(a,"current")).identity().equals(B.identity()),"fullscreen LEFT C→B");
            categoryChoice(a,"Sports");check(rows(a).size()==2&&((Playlist.Entry)uiField(a,"current")).identity().equals(B.identity()),"active Sports category selected without interrupting B");
            SystemClock.sleep(300);sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_RIGHT);waitRendered(a);check(((Playlist.Entry)uiField(a,"current")).identity().equals(A.identity()),"Sports RIGHT wraps B→A, skips Taiwan C");
            SystemClock.sleep(300);sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_LEFT);waitRendered(a);check(((Playlist.Entry)uiField(a,"current")).identity().equals(B.identity()),"Sports LEFT wraps A→B");
            categoryChoice(a,"Taiwan");check(rows(a).size()==1&&((Playlist.Entry)uiField(a,"current")).identity().equals(B.identity()),"current B outside newly filtered Taiwan list");
            SystemClock.sleep(300);sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_RIGHT);waitRendered(a);check(((Playlist.Entry)uiField(a,"current")).identity().equals(C.identity()),"current absent from filter uses whole catalog B→C");
            categoryChoice(a,"All channels");SystemClock.sleep(300);sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_RIGHT);waitRendered(a);check(((Playlist.Entry)uiField(a,"current")).identity().equals(A.identity()),"whole catalog RIGHT wraps C→A");
            invoke(a,"selectEntry",new Class<?>[]{Playlist.Entry.class,int.class},Playlist.sample(),-1);waitRendered(a);
            int favoriteSize=((Set)uiField(a,"favorites")).size();SystemClock.sleep(300);sendKeyDownUpSync(KeyEvent.KEYCODE_POUND);waitForIdleSync();
            check(((Set)uiField(a,"favorites")).size()==favoriteSize,"fullscreen # cannot favorite local self-test/non-program");
            check(true,"TV_REMOTE_SHORTCUTS_PASS");
            RxMeter meter=new RxMeter();check(!meter.sample(1000,2000,1000).known(),"Rx first counter sample is unknown baseline");
            RxMeter.Rate uidRate=meter.sample(126000,252000,2000);
            check(uidRate.source.equals("App Rx")&&Math.abs(uidRate.megabitsPerSecond-1.0)<0.0001,"counter math: 125000 UID bytes / 1s = 1.00 Mb/s App Rx");
            RxMeter.Rate boxRate=meter.sample(126000,502000,3000);
            check(boxRate.source.equals("Box Rx")&&Math.abs(boxRate.megabitsPerSecond-2.0)<0.0001,"zero UID delta uses actual aggregate Box Rx 2.00 Mb/s");
            check(!meter.sample(-1,-1,4000).known(),"unsupported counters yield Rx unknown");
            meter.reset();check(!meter.sample(500000,900000,5000).known()&&!meter.sample(1,2,6000).known(),"counter reset/rollback never yields invented negative rate");
            waitForIdleSync();check((Boolean)uiField(a,"hidden")&&((TextView)uiField(a,"badgeMetrics")).getVisibility()==android.view.View.VISIBLE,"actual fullscreen compact metrics second line visible");
            String badgeText=((TextView)uiField(a,"badgeMetrics")).getText().toString();
            check(badgeText.contains("1280×720")&&badgeText.contains("Advertised —"),"actual decoded 1280×720 and unknown Auto advertised rate displayed honestly: "+badgeText);
            int[] nameRect=rect(a,"channelBadge"),metricRect=rect(a,"badgeMetrics"),badgeBounds=rect(a,"videoBox");
            check(metricRect[1]>=nameRect[1]+nameRect[3]&&metricRect[0]>=badgeBounds[0]&&metricRect[0]+metricRect[2]<=badgeBounds[0]+badgeBounds[2]&&metricRect[1]+metricRect[3]<badgeBounds[1]+badgeBounds[3]/3,"actual compact two-line badge remains inside safe top-right");
            check((Boolean)uiField(a,"rxSampling"),"2-second RX sampler only started on rendered foreground playback");
            SystemClock.sleep(2300);waitForIdleSync();RxMeter.Rate live=(RxMeter.Rate)uiField(a,"rxRate");
            check(((TextView)uiField(a,"badgeMetrics")).getText().toString().contains(live.label())&&(live.source.equals("App Rx")||live.source.equals("Box Rx")||!live.known()),"actual live badge reports labelled aggregate rate or unknown, not video bitrate: "+live.label());
            android.media.AudioManager audio=(android.media.AudioManager)a.getSystemService(android.content.Context.AUDIO_SERVICE);int systemVolume=audio.getStreamVolume(android.media.AudioManager.STREAM_MUSIC);
            Object mutePlayer=uiField(a,"player"),muteJob=uiField(a,"activeJob");check(!(Boolean)uiField(a,"appMuted"),"app mute defaults off during current activity");
            sendKeyDownUpSync(KeyEvent.KEYCODE_0);for(int i=0;i<50&&((Float)field(muteJob,"appliedVolume"))!=0f;i++)SystemClock.sleep(100);
            check((Boolean)uiField(a,"appMuted")&&((Float)field(muteJob,"appliedVolume"))==0f&&uiField(a,"player")==mutePlayer&&audio.getStreamVolume(android.media.AudioManager.STREAM_MUSIC)==systemVolume,"physical 0 applies native per-player volume(0,0) without touching system volume or player");
            check(((TextView)uiField(a,"badgeMetrics")).getText().toString().contains("Mute"),"mute label reflects successfully applied per-player gain");
            waitForIdleSync();TextView muteOsd=(TextView)uiField(a,"muteOsd");check(muteOsd.getVisibility()==android.view.View.VISIBLE&&muteOsd.getText().toString().contains("MUTED")&&muteOsd.getCompoundDrawables()[0]!=null&&!muteOsd.isFocusable(),"actual mute OSD text and speaker icon visible without focus capture");
            int[] osd=rect(a,"muteOsd"),bb=rect(a,"videoBox"),metrics=rect(a,"badgeMetrics");check(osd[0]>=bb[0]&&osd[1]>=bb[1]&&osd[0]+osd[2]<=bb[0]+bb[2]&&osd[1]>=metrics[1]+metrics[3]&&osd[1]+osd[3]<bb[1]+bb[3]/2,"mute OSD safe and separate from top-right metrics and bottom captions");
            SystemClock.sleep(2800);waitForIdleSync();check(muteOsd.getVisibility()==android.view.View.VISIBLE,"mute OSD persists longer than transient status timer");shot(a,"public-mute-osd.png");
            sendKeyDownUpSync(KeyEvent.KEYCODE_NUMPAD_0);for(int i=0;i<50&&((Float)field(muteJob,"appliedVolume"))!=1f;i++)SystemClock.sleep(100);
            check(!(Boolean)uiField(a,"appMuted")&&((Float)field(muteJob,"appliedVolume"))==1f&&uiField(a,"player")==mutePlayer&&audio.getStreamVolume(android.media.AudioManager.STREAM_MUSIC)==systemVolume,"physical NUMPAD0 unmute applies volume(1,1) same player, system unchanged");
            waitForIdleSync();check(muteOsd.getVisibility()==android.view.View.VISIBLE&&muteOsd.getText().toString().contains("SOUND ON"),"actual unmute feedback shows sound on");
            SystemClock.sleep(2700);waitForIdleSync();check(muteOsd.getVisibility()==android.view.View.GONE,"unmute OSD auto hides after 2.5s");
            long muteTime=SystemClock.uptimeMillis();sendKeySync(new KeyEvent(muteTime,muteTime,KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_0,3));waitForIdleSync();
            check(!(Boolean)uiField(a,"appMuted"),"held 0 repeat down does not toggle app mute");
            sendKeySync(new KeyEvent(muteTime,SystemClock.uptimeMillis(),KeyEvent.ACTION_UP,KeyEvent.KEYCODE_0,0));for(int i=0;i<50&&((Float)field(muteJob,"appliedVolume"))!=0f;i++)SystemClock.sleep(100);
            check((Boolean)uiField(a,"appMuted")&&((Float)field(muteJob,"appliedVolume"))==0f,"0 release toggles app mute once");
            // Direct current-channel change while muted; A is a long synthetic silent fixture.
            List<Playlist.Entry> muteCatalog=new ArrayList<>();muteCatalog.add(A);muteCatalog.add(B);
            invoke(a,"replaceCatalog",new Class<?>[]{List.class,String.class},muteCatalog,"Mute channel switch fixture");
            SystemClock.sleep(300);sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_RIGHT);waitRendered(a);
            Object newMuteJob=uiField(a,"activeJob"),newMutePlayer=uiField(a,"player");
            check(((Playlist.Entry)uiField(a,"current")).identity().equals(A.identity())&&(Boolean)uiField(a,"appMuted")&&((Float)field(newMuteJob,"appliedVolume"))==0f&&newMutePlayer!=mutePlayer,"actual new channel inherits app mute before first frame");
            waitForIdleSync();check(muteOsd.getVisibility()==android.view.View.VISIBLE&&muteOsd.getText().toString().contains("MUTED"),"mute OSD persists across actual channel switch");
            sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_UP);waitForIdleSync();check(!(Boolean)uiField(a,"hidden")&&muteOsd.getVisibility()==android.view.View.VISIBLE&&((TextView)uiField(a,"summary")).getText().toString().contains("UNMUTE"),"list remains navigable with persistent mute state");
            sendKeyDownUpSync(KeyEvent.KEYCODE_BACK);waitForIdleSync();check((Boolean)uiField(a,"hidden")&&muteOsd.getVisibility()==android.view.View.VISIBLE,"Back restores fullscreen with same mute OSD");
            menuChoice(a,11);for(int i=0;i<50&&((Float)field(newMuteJob,"appliedVolume"))!=1f;i++)SystemClock.sleep(100);
            check(!(Boolean)uiField(a,"appMuted")&&((Float)field(newMuteJob,"appliedVolume"))==1f&&uiField(a,"player")==newMutePlayer&&audio.getStreamVolume(android.media.AudioManager.STREAM_MUSIC)==systemVolume,"physical app mute Menu fallback unmutes actual current channel with system unchanged");
            check(((TextView)uiField(a,"badgeMetrics")).getText().toString().contains("640×480"),"badge updates actual decoded new-channel resolution");
            sendKeyDownUpSync(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE);waitForIdleSync();
            check((Boolean)uiField(a,"paused")&&!(Boolean)uiField(a,"rxSampling"),"paused playback stops RX sampling");
            sendKeyDownUpSync(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE);waitForIdleSync();
            check(!(Boolean)uiField(a,"paused")&&(Boolean)uiField(a,"rxSampling"),"resume starts a fresh RX sampling baseline");
            menuChoice(a,8);check(!(Boolean)uiField(a,"rxSampling")&&((TextView)uiField(a,"badgeMetrics")).getVisibility()==android.view.View.GONE,"badge disabled stops RX sampling and hides both lines");
            menuChoice(a,8);check((Boolean)uiField(a,"rxSampling"),"badge reenabled restarts lightweight RX sampling");
            final Activity priorMetrics=a;runOnMainSync(priorMetrics::finish);waitForIdleSync();
            check(!(Boolean)uiField(priorMetrics,"rxSampling"),"actual Activity background/destroy stops RX sampler");
            a=launch();for(int i=0;i<80&&!(Boolean)uiField(a,"startupReady");i++)SystemClock.sleep(200);
            check(!(Boolean)uiField(a,"rxSampling")&&!(Boolean)uiField(a,"appMuted"),"fresh launch without available current source has no RX sampling and app mute resets");
            check(true,"TV_MUTE_RX_PASS");






            AvailabilityState avail=new AvailabilityState();long now=100000;
            avail.head(200,now);check(avail.reachable()&&!avail.gray(now),"synthetic HEAD 200 only reachable");
            avail.head(-1,now+1);avail.head(403,now+2);avail.head(405,now+3);avail.head(429,now+4);
            check(!avail.gray(now+4),"synthetic timeout/403/405/429 not marked unavailable");
            avail.head(404,now+5);check(!avail.gray(now+5),"one definitive 404 not gray");
            avail.head(410,now+6);check(avail.gray(now+6),"two definitive failures temporarily gray");
            avail.head(200,now+7);check(!avail.gray(now+7),"HEAD recovery restores head-only hint");
            avail.playbackError(now+8);avail.head(200,now+9);check(avail.gray(now+9),"actual playback failure stays gray despite reachable HEAD");
            avail.playbackSuccess();check(!avail.gray(now+10),"actual successful retry clears hint");
            done.putString("stream","CATALOG_ALL_PASS\n");finish(Activity.RESULT_OK,done);
        }catch(Throwable t){done.putString("stream","CATALOG_FAIL "+t+"\n");finish(Activity.RESULT_CANCELED,done);}
        finally{if(a!=null){final Activity x=a;runOnMainSync(x::finish);}}
    }
}
