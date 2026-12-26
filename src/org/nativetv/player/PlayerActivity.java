package org.nativetv.player;
import android.app.*;
import android.content.*;
import android.content.res.AssetFileDescriptor;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.StateListDrawable;
import android.media.*;
import android.net.Uri;
import android.os.*;
import android.provider.OpenableColumns;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

public final class PlayerActivity extends Activity implements SurfaceHolder.Callback {
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final ExecutorService work=Executors.newSingleThreadExecutor();
    private CatalogStore catalog;
    private boolean refreshRunning,hasLocalCatalog;
    private final Map<String,AvailabilityState> availability=new HashMap<>();
    private int firstFrameSeconds=20;
    private int browseIndex;
    private long lastMoveAt;
    private final ArrayList<Playlist.Entry> entries=new ArrayList<>(),allEntries=new ArrayList<>();
    private final Set<String> favorites=new HashSet<>();
    private boolean favoritesOnly;
    private boolean resumeEnabled=true,resumePending=true,startupReady,foreground;
    private long resumeSequence;
    private String categoryFilter="";
    private AlertDialog categoryDialog;
    private static final int BROWSE_COLOR=0xFF23667C,PLAY_COLOR=0xFF183E43;
    private final int PICK_PLAYLIST=100,PICK_VIDEO=101;
    private FrameLayout root,videoBox;
    private LinearLayout panel;
    private SurfaceView surface;
    private ListView list;
    private Rows adapter;
    private TextView state,summary,channelInfo,channelBadge,badgeMetrics,captionView;
    private LinearLayout badgeBox;
    private TextView muteOsd;
    private long muteOsdRevision;
    private boolean unmuteFeedback;
    private final android.graphics.drawable.Drawable muteIcon=new SpeakerIcon(true),soundIcon=new SpeakerIcon(false);
    private volatile boolean appMuted;
    private long lastMuteAt;
    private final RxMeter rxMeter=new RxMeter();
    private RxMeter.Rate rxRate=RxMeter.unknown();
    private boolean rxSampling;
    private volatile String captionPreference="off";
    private AlertDialog captionDialog;
    private long captionCue;
    private boolean badgeEnabled=true;
    private HlsQuality.Mode qualityMode=HlsQuality.Mode.AUTO;
    private String activeQualityLabel="Auto";
    private AlertDialog qualityDialog;
    private final ThreadPoolExecutor qualityWorker=new ThreadPoolExecutor(1,1,15,TimeUnit.SECONDS,new ArrayBlockingQueue<>(1),new ThreadPoolExecutor.DiscardOldestPolicy());
    private AtomicBoolean qualityCancellation;private long qualitySequence,lastStarAt,lastPoundAt,lastZapAt,lastPageAt;
    private long stateRevision;private boolean stateTransient,buffering;private String transientUnderlying;private long transientGeneration;
    private AlertDialog menuDialog;
    private MediaPlayer player;
    private PlaybackJob activeJob;
    private final ThreadPoolExecutor prepareWorkers=new ThreadPoolExecutor(2,2,15,TimeUnit.SECONDS,new ArrayBlockingQueue<>(1),new ThreadPoolExecutor.DiscardOldestPolicy());
    private final ThreadPoolExecutor controlWorkers=new ThreadPoolExecutor(2,2,15,TimeUnit.SECONDS,new LinkedBlockingQueue<>());
    private final Semaphore nativeSlots=new Semaphore(3);
    private final Object surfaceLock=new Object();
    private PlaybackJob surfaceOwner;
    private boolean overlayMode;
    private int safePercent=3;
    private AlertDialog fitDialog,timeoutDialog;
    private Playlist.Entry current;
    private boolean surfaceReady,prepared,rendered,destroyed,hidden,paused,pendingOpen;
    private int starts,videoWidth,videoHeight,activeIndex=-1;
    private long generation;
    @Override public void onCreate(Bundle b){
        super.onCreate(b);prepareWorkers.allowCoreThreadTimeOut(true);controlWorkers.allowCoreThreadTimeOut(true);qualityWorker.allowCoreThreadTimeOut(true);getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        resumeEnabled=getPreferences(MODE_PRIVATE).getBoolean("resume-last-enabled",true);
        badgeEnabled=getPreferences(MODE_PRIVATE).getBoolean("channel-badge-enabled",true);
        captionPreference=getPreferences(MODE_PRIVATE).getString("caption-language","off");
        try{qualityMode=HlsQuality.Mode.valueOf(getPreferences(MODE_PRIVATE).getString("quality-mode","AUTO"));}catch(Exception ignored){}
        firstFrameSeconds=getPreferences(MODE_PRIVATE).getInt("first-frame-seconds",20);if(firstFrameSeconds!=15&&firstFrameSeconds!=20&&firstFrameSeconds!=30&&firstFrameSeconds!=40)firstFrameSeconds=20;
        safePercent=getPreferences(MODE_PRIVATE).getInt("tv-safe-percent",3);if(safePercent!=0&&safePercent!=3&&safePercent!=5)safePercent=3;
        root=new FrameLayout(this);root.setBackgroundColor(Color.BLACK);
        videoBox=new FrameLayout(this);videoBox.setBackgroundColor(Color.BLACK);
        root.addView(videoBox,new FrameLayout.LayoutParams(-1,-1));
        surface=new SurfaceView(this);surface.getHolder().addCallback(this);
        videoBox.addView(surface,new FrameLayout.LayoutParams(-1,-1,Gravity.CENTER));
        state=new TextView(this);state.setTextColor(Color.WHITE);state.setTextSize(17);state.setPadding(dp(12),dp(8),dp(12),dp(8));state.setBackgroundColor(0xB0101D30);
        FrameLayout.LayoutParams sp=new FrameLayout.LayoutParams(-2,-2,Gravity.TOP|Gravity.LEFT);sp.setMargins(dp(12),dp(12),dp(12),0);videoBox.addView(state,sp);
        badgeBox=new LinearLayout(this);badgeBox.setOrientation(LinearLayout.VERTICAL);badgeBox.setGravity(Gravity.RIGHT);badgeBox.setPadding(dp(9),dp(5),dp(9),dp(5));badgeBox.setBackgroundColor(0x9608111D);badgeBox.setVisibility(View.GONE);
        channelBadge=new TextView(this);channelBadge.setTextColor(Color.WHITE);channelBadge.setTextSize(14);channelBadge.setSingleLine(true);channelBadge.setEllipsize(android.text.TextUtils.TruncateAt.END);channelBadge.setVisibility(View.GONE);badgeBox.addView(channelBadge,new LinearLayout.LayoutParams(-2,-2));
        badgeMetrics=new TextView(this);badgeMetrics.setTextColor(0xFFE1EBF4);badgeMetrics.setTextSize(12);badgeMetrics.setSingleLine(true);badgeMetrics.setEllipsize(android.text.TextUtils.TruncateAt.END);badgeMetrics.setVisibility(View.GONE);badgeBox.addView(badgeMetrics,new LinearLayout.LayoutParams(-2,-2));
        FrameLayout.LayoutParams bp=new FrameLayout.LayoutParams(-2,-2,Gravity.TOP|Gravity.RIGHT);bp.topMargin=dp(12);bp.rightMargin=dp(12);videoBox.addView(badgeBox,bp);
        muteOsd=new TextView(this);muteOsd.setTextSize(20);muteOsd.setTypeface(Typeface.DEFAULT_BOLD);muteOsd.setGravity(Gravity.CENTER_VERTICAL);muteOsd.setPadding(dp(14),dp(9),dp(14),dp(9));muteOsd.setCompoundDrawablePadding(dp(10));muteOsd.setFocusable(false);muteOsd.setClickable(false);muteOsd.setVisibility(View.GONE);
        FrameLayout.LayoutParams mo=new FrameLayout.LayoutParams(-2,-2,Gravity.TOP|Gravity.LEFT);mo.leftMargin=dp(12);mo.topMargin=dp(12);videoBox.addView(muteOsd,mo);
        View.OnLayoutChangeListener reposition=(v,l,t,r,bm,ol,ot,orr,ob)->positionMuteOsd();state.addOnLayoutChangeListener(reposition);badgeBox.addOnLayoutChangeListener(reposition);
        captionView=new TextView(this);captionView.setTextColor(Color.WHITE);captionView.setTextSize(19);captionView.setGravity(Gravity.CENTER);captionView.setPadding(dp(12),dp(6),dp(12),dp(6));captionView.setMaxLines(3);captionView.setEllipsize(android.text.TextUtils.TruncateAt.END);captionView.setBackgroundColor(0xC008111D);captionView.setVisibility(View.GONE);videoBox.addView(captionView,new FrameLayout.LayoutParams(-2,-2,Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL));
        panel=new LinearLayout(this);panel.setOrientation(LinearLayout.VERTICAL);panel.setBackgroundColor(0xFF111E32);panel.setPadding(dp(12),dp(10),dp(12),dp(8));
        TextView title=new TextView(this);title.setText("Zapper TV");title.setTextColor(Color.WHITE);title.setTypeface(Typeface.DEFAULT_BOLD);title.setTextSize(21);title.setPadding(dp(6),0,0,dp(5));panel.addView(title,new LinearLayout.LayoutParams(-1,-2));
        summary=new TextView(this);summary.setTextSize(13);summary.setTextColor(0xFFBCD8E8);summary.setPadding(dp(6),0,0,dp(8));panel.addView(summary,new LinearLayout.LayoutParams(-1,-2));
        channelInfo=new TextView(this);channelInfo.setTextSize(13);channelInfo.setTextColor(0xFFE5EDF2);channelInfo.setMaxLines(2);channelInfo.setEllipsize(android.text.TextUtils.TruncateAt.END);channelInfo.setPadding(dp(6),dp(2),dp(6),dp(8));panel.addView(channelInfo,new LinearLayout.LayoutParams(-1,-2));
        list=new ListView(this);list.setFocusable(true);list.setFocusableInTouchMode(true);list.setItemsCanFocus(false);
        list.setDivider(new ColorDrawable(0xFF26364D));list.setDividerHeight(dp(1));list.setCacheColorHint(Color.TRANSPARENT);
        list.setSelector(new ColorDrawable(Color.TRANSPARENT));
        catalog=new CatalogStore(this);
        try{catalog.externalFile();}catch(IOException ignored){}
        try{entries.addAll(catalog.lastGood());hasLocalCatalog=true;}catch(IOException ignored){}
        if(entries.isEmpty())try{entries.addAll(readOfficial());}catch(Exception e){entries.add(Playlist.sample());}
        allEntries.addAll(entries);favorites.addAll(getPreferences(MODE_PRIVATE).getStringSet("favorites",Collections.emptySet()));
        String filter=getPreferences(MODE_PRIVATE).getString("catalog-filter","all");favoritesOnly="favorites".equals(filter);categoryFilter=filter.startsWith("group:")?filter.substring(6):"";entries.clear();for(Playlist.Entry row:allEntries)if(matchesFilter(row))entries.add(row);
        adapter=new Rows();list.setAdapter(adapter);list.setChoiceMode(ListView.CHOICE_MODE_NONE);
        list.setOnItemClickListener((p,v,position,id)->{browseIndex=position;renderVisible();select(position);});
panel.addView(list,new LinearLayout.LayoutParams(-1,0,1));root.addView(panel,new FrameLayout.LayoutParams(dp(350),-1,Gravity.RIGHT));
        setContentView(root);immersive();root.addOnLayoutChangeListener((v,l,t,r,bt,ol,ot,orr,ob)->{if(r-l!=orr-ol||bt-t!=ob-ot)layoutVideo();});
        root.post(()->{layoutVideo();list.requestFocus();ensureBrowseVisible();});
        setState((hasLocalCatalog?"Saved local channel list":"No channels imported · Menu to import or play demo")+" · Select OK to play");refreshSummary();
        String saved=getPreferences(MODE_PRIVATE).getString("playlist-uri",null);
        boolean external=false;try{external=catalog.externalFile().isFile();}catch(IOException ignored){}
        if(external)refreshCatalog();else if(saved!=null&&!hasLocalCatalog)loadPlaylist(Uri.parse(saved),false);else finishStartupCatalog();

    }
    private int dp(float n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private void setState(String s){stateRevision++;stateTransient=false;transientUnderlying=null;if(state!=null){state.setText(s);state.setVisibility(View.VISIBLE);}}
    private void hideState(){stateRevision++;stateTransient=false;transientUnderlying=null;if(state!=null)state.setVisibility(View.GONE);}
    private boolean actionableStatus(String previous,long previousGeneration){
        if(previous==null||generation!=previousGeneration)return false;
        if(previous.startsWith("Buffering"))return buffering;
        if(previous.startsWith("Opening")||previous.startsWith("Waiting"))return !rendered&&(activeJob!=null||pendingOpen);
        if(previous.startsWith("Playback timeout")||previous.startsWith("Cannot play")||previous.startsWith("Cannot open")||previous.startsWith("Cannot start"))return activeJob==null&&current!=null;
        return false;
    }
    private void transientState(String s){
        String previous=stateTransient?transientUnderlying:state!=null&&state.getVisibility()==View.VISIBLE?state.getText().toString():null;
        long previousGeneration=stateTransient?transientGeneration:generation;
        setState(s);stateTransient=true;transientUnderlying=previous;transientGeneration=previousGeneration;long revision=stateRevision;
        ui.postDelayed(()->{if(!destroyed&&stateRevision==revision){if(actionableStatus(previous,previousGeneration))setState(previous);else hideState();}},3000);
    }
    private void refreshSummary(){if(summary==null)return;int unavailable=0;long now=System.currentTimeMillis();for(Playlist.Entry row:entries){AvailabilityState a=availability.get(row.uri);if(a!=null&&a.gray(now))unavailable++;}
        String scan="Playback availability";
        refreshInfo();
        summary.setText((favoritesOnly?"Favorites · ":categoryFilter.isEmpty()?"All channels · ":categoryFilter+" · ")+entries.size()+" items · "+unavailable+" unavailable\n"+scan+" · ↑↓ browse · OK play · # ★ · * quality · 0 "+(appMuted?"UNMUTE":"MUTE"));
    }

    private void refreshInfo(){
        if(channelInfo==null)return;Playlist.Entry row=browseIndex>=0&&browseIndex<entries.size()?entries.get(browseIndex):null;
        channelInfo.setText(row==null?"No channel in this list":row.description.isEmpty()?row.group+" · "+row.title:row.description);
    }
    private void immersive(){getWindow().getDecorView().setSystemUiVisibility(5894|View.SYSTEM_UI_FLAG_LAYOUT_STABLE);}
    @Override public void onWindowFocusChanged(boolean focus){super.onWindowFocusChanged(focus);if(focus)immersive();}
    private void layoutVideo(){
        int w=root.getWidth(),h=root.getHeight();if(w<=0||h<=0)return;
        int insetX=Math.round(w*safePercent/100f),insetY=Math.round(h*safePercent/100f);
        int usableW=Math.max(1,w-2*insetX),usableH=Math.max(1,h-2*insetY);
        int pw=hidden?0:Math.min(Math.max(dp(320),Math.round(usableW*.34f)),usableW/2);
        int videoBoxWidth=overlayMode?usableW:usableW-pw;
        FrameLayout.LayoutParams box=new FrameLayout.LayoutParams(videoBoxWidth,usableH,Gravity.LEFT|Gravity.TOP);
        box.leftMargin=insetX;box.topMargin=insetY;videoBox.setLayoutParams(box);
        FrameLayout.LayoutParams pp=new FrameLayout.LayoutParams(pw,usableH,Gravity.RIGHT|Gravity.TOP);
        pp.rightMargin=insetX;pp.topMargin=insetY;panel.setLayoutParams(pp);panel.setVisibility(hidden?View.GONE:View.VISIBLE);
        float aspect=videoWidth>0&&videoHeight>0?(float)videoWidth/videoHeight:16f/9f;
        int vw=videoBoxWidth,vh=Math.round(vw/aspect);if(vh>usableH){vh=usableH;vw=Math.round(vh*aspect);}
        surface.setLayoutParams(new FrameLayout.LayoutParams(Math.max(1,vw),Math.max(1,vh),Gravity.CENTER));
        channelBadge.setMaxWidth(Math.max(dp(100),videoBoxWidth/2));badgeMetrics.setMaxWidth(Math.max(dp(100),(int)(videoBoxWidth*.62f)));updateBadge();
        int obstruction=overlayMode&&!hidden?pw:0;FrameLayout.LayoutParams cp=new FrameLayout.LayoutParams(-2,-2,Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL);cp.leftMargin=dp(12);cp.rightMargin=dp(12)+obstruction;cp.bottomMargin=dp(18);captionView.setLayoutParams(cp);captionView.setMaxWidth(Math.max(dp(100),videoBoxWidth-obstruction-dp(32)));
    }
    private void setSafePercent(int value){if(value!=0&&value!=3&&value!=5)return;safePercent=value;getPreferences(MODE_PRIVATE).edit().putInt("tv-safe-percent",value).apply();layoutVideo();list.post(()->{if(!destroyed&&!hidden)ensureBrowseVisible();});}
    private void screenFitMenu(){
        String[] choices={"0% · Original screen (no inset)","3% · TV safe (default)","5% · Extra TV safe"};
        fitDialog=new AlertDialog.Builder(this).setTitle("TV screen fit · no cropping").setSingleChoiceItems(choices,safePercent==0?0:safePercent==3?1:2,(d,index)->{setSafePercent(new int[]{0,3,5}[index]);d.dismiss();}).setNegativeButton("Cancel",null).create();
        AlertDialog dialog=fitDialog;dialog.setOnDismissListener(d->{if(fitDialog==dialog)fitDialog=null;});dialog.show();ListView chooser=dialog.getListView();if(chooser!=null){chooser.setFocusable(true);chooser.setFocusableInTouchMode(true);chooser.requestFocusFromTouch();chooser.setSelection(safePercent==0?0:safePercent==3?1:2);}
    }

    private void clearCaption(){captionCue++;if(captionView!=null){captionView.setText("");captionView.setVisibility(View.GONE);}}
    private void showCaption(PlaybackJob job,long epoch,String text,long durationMs){
        if(!active(job)||job.captionEpoch.get()!=epoch||job.selectedCaption==null||paused)return;
        String safe=CaptionSupport.cleanText(text);if(safe.isEmpty()){clearCaption();return;}
        long cue=++captionCue;captionView.setText(safe);captionView.setVisibility(View.VISIBLE);
        ui.postDelayed(()->{if(active(job)&&job.captionEpoch.get()==epoch&&captionCue==cue)clearCaption();},Math.max(200,Math.min(durationMs,15000)));
    }
    private static final class SpeakerIcon extends android.graphics.drawable.Drawable {
        private final boolean muted;private final android.graphics.Paint paint=new android.graphics.Paint(3);
        SpeakerIcon(boolean muted){this.muted=muted;}
        @Override public void draw(android.graphics.Canvas c){c.save();android.graphics.Rect b=getBounds();c.translate(b.left,b.top);c.scale(b.width()/24f,b.height()/24f);paint.setColor(Color.WHITE);paint.setStyle(android.graphics.Paint.Style.FILL);
            android.graphics.Path p=new android.graphics.Path();p.moveTo(2,9);p.lineTo(6,9);p.lineTo(12,4);p.lineTo(12,20);p.lineTo(6,15);p.lineTo(2,15);p.close();c.drawPath(p,paint);
            paint.setStyle(android.graphics.Paint.Style.STROKE);paint.setStrokeWidth(2.2f);paint.setStrokeCap(android.graphics.Paint.Cap.ROUND);
            if(muted){c.drawLine(16,8,22,16,paint);c.drawLine(22,8,16,16,paint);}else{c.drawArc(10,6,20,18,-65,130,false,paint);c.drawArc(9,2,25,22,-63,126,false,paint);}c.restore();}
        @Override public void setAlpha(int alpha){paint.setAlpha(alpha);}
        @Override public void setColorFilter(android.graphics.ColorFilter f){paint.setColorFilter(f);}
        @Override public int getOpacity(){return android.graphics.PixelFormat.TRANSLUCENT;}
    }
    private void positionMuteOsd(){
        if(muteOsd==null||muteOsd.getVisibility()!=View.VISIBLE)return;
        int top=dp(12);if(state.getVisibility()==View.VISIBLE)top=Math.max(top,state.getBottom()+dp(8));
        if(badgeBox.getVisibility()==View.VISIBLE)top=Math.max(top,badgeBox.getBottom()+dp(8));
        FrameLayout.LayoutParams p=(FrameLayout.LayoutParams)muteOsd.getLayoutParams();if(p.topMargin!=top){p.topMargin=top;muteOsd.setLayoutParams(p);}
    }
    private void updateMuteOsd(){
        if(muteOsd==null)return;
        boolean visible=appMuted||unmuteFeedback;muteOsd.setVisibility(visible?View.VISIBLE:View.GONE);if(!visible)return;
        PlaybackJob job=activeJob;
        boolean confirmed=job!=null&&job.appliedVolume==(appMuted?0f:1f);
        String message=appMuted?(confirmed?"静音  ·  MUTED":"静音请求  ·  MUTE PENDING"):(confirmed?"声音开启  ·  SOUND ON":"声音开启请求  ·  SOUND REQUESTED");
        if(message.contentEquals(muteOsd.getText())){positionMuteOsd();return;}muteOsd.setText(message);muteOsd.setContentDescription(message+" · 0");
        muteOsd.setTextColor(Color.WHITE);
        android.graphics.drawable.GradientDrawable bg=new android.graphics.drawable.GradientDrawable();bg.setColor(appMuted?0xF0A22F32:0xE0236E55);bg.setCornerRadius(dp(10));muteOsd.setBackground(bg);
        android.graphics.drawable.Drawable icon=appMuted?muteIcon:soundIcon;icon.setBounds(0,0,dp(28),dp(28));muteOsd.setCompoundDrawables(icon,null,null,null);
        positionMuteOsd();
    }
    private void updateBadge(){
        if(channelBadge==null)return;updateMuteOsd();boolean show=badgeEnabled&&hidden&&current!=null&&activeJob!=null&&rendered;
        int vis=show?View.VISIBLE:View.GONE;badgeBox.setVisibility(vis);channelBadge.setVisibility(vis);badgeMetrics.setVisibility(vis);
        if(show){
            channelBadge.setText(current.title);channelBadge.setContentDescription("Current channel: "+current.title);
            HlsQuality.Choice choice=activeJob.resolvedChoice;long advertised=choice==null?0:choice.advertisedBandwidth;
            String resolution=videoWidth>0&&videoHeight>0?videoWidth+"×"+videoHeight:"Resolution —";
            String bandwidth=advertised>0?String.format(Locale.ROOT,"Advertised %.2f Mb/s",advertised/1_000_000.0):"Advertised —";
            badgeMetrics.setText(resolution+" · "+bandwidth+" · "+rxRate.label()+(appMuted?(activeJob.appliedVolume==0f?" · Mute":" · Mute —"):""));
            badgeMetrics.setContentDescription("Actual resolution "+resolution+"; "+bandwidth+"; "+rxRate.label()+" aggregate, not stream bitrate"+(appMuted?(activeJob.appliedVolume==0f?"; app muted":"; app mute requested"):""));
        }
    }
    private boolean canSampleRx(){return foreground&&!destroyed&&badgeEnabled&&activeJob!=null&&rendered&&!paused;}
    private final Runnable rxTick=new Runnable(){@Override public void run(){
        if(!canSampleRx()){stopRx();return;}sampleRx();ui.postDelayed(this,2000);
    }};
    private void sampleRx(){
        long uid=-1,box=-1;
        try{uid=android.net.TrafficStats.getUidRxBytes(android.os.Process.myUid());box=android.net.TrafficStats.getTotalRxBytes();}catch(Exception ignored){}
        rxRate=rxMeter.sample(uid,box,SystemClock.elapsedRealtime());updateBadge();
    }
    private void startRx(){if(!canSampleRx()||rxSampling)return;rxSampling=true;rxMeter.reset();sampleRx();ui.postDelayed(rxTick,2000);}
    private void stopRx(){ui.removeCallbacks(rxTick);rxSampling=false;rxMeter.reset();rxRate=RxMeter.unknown();updateBadge();}
    private void toggleBadge(){badgeEnabled=!badgeEnabled;getPreferences(MODE_PRIVATE).edit().putBoolean("channel-badge-enabled",badgeEnabled).apply();if(badgeEnabled)startRx();else stopRx();updateBadge();}
    private void toggleMute(){
        appMuted=!appMuted;long revision=++muteOsdRevision;unmuteFeedback=!appMuted;
        PlaybackJob job=activeJob;if(job!=null&&prepared)job.applyAppVolume(appMuted,true);
        updateBadge();refreshSummary();
        if(unmuteFeedback)ui.postDelayed(()->{if(!destroyed&&muteOsdRevision==revision&&!appMuted){unmuteFeedback=false;updateMuteOsd();}},2500);
    }
    private void togglePanel(){hidden=!hidden;overlayMode=true;layoutVideo();if(!hidden){list.requestFocus();ensureBrowseVisible();}else root.requestFocus();}
    private List<Playlist.Entry> readOfficial()throws IOException{
        return Collections.singletonList(Playlist.sample());
    }
    private String selectedIdentity(){return browseIndex>=0&&browseIndex<entries.size()?entries.get(browseIndex).identity():null;}
    private void replaceCatalog(List<Playlist.Entry> rows,String status){
        String selected=selectedIdentity();allEntries.clear();allEntries.addAll(rows);rebuildView(selected,0);transientState(status);
    }
    private void rebuildView(String selected,int fallback){
        entries.clear();for(Playlist.Entry row:allEntries)if(matchesFilter(row))entries.add(row);
        activeIndex=-1;browseIndex=Math.max(0,Math.min(fallback,entries.size()-1));
        for(int i=0;i<entries.size();i++){Playlist.Entry row=entries.get(i);if(selected!=null&&row.identity().equals(selected))browseIndex=i;if(current!=null&&row.identity().equals(current.identity()))activeIndex=i;}
        adapter.notifyDataSetChanged();refreshSummary();list.post(()->{if(!destroyed)ensureBrowseVisible();});
    }
    private Playlist.Entry playingFavoriteTarget(){return current!=null&&!current.sample&&activeJob!=null&&rendered&&findByIdentity(current.identity())!=null?current:null;}
    private String favoriteLabel(Playlist.Entry target,boolean playing){
        if(target==null)return playing?"Playing channel favorite · unavailable":"Add / remove favorite";
        return (favorites.contains(target.identity())?"Remove ":"Add ")+(playing?"playing channel":"selected channel")+" favorite ★";
    }
    private void toggleFavoriteFor(Playlist.Entry row,boolean playing){
        if(row==null){if(playing)transientState("No playing channel available to favorite");return;}
        String selected=selectedIdentity(),key=row.identity();boolean added=favorites.add(key);if(!added)favorites.remove(key);
        getPreferences(MODE_PRIVATE).edit().putStringSet("favorites",new HashSet<>(favorites)).apply();
        if(favoritesOnly&&!added)rebuildView(selected,browseIndex);else renderVisible();
        if(playing||current==null)transientState((added?"Added favorite: ":"Removed favorite: ")+row.title);
    }
    private void toggleFavorite(){if(hidden){toggleFavoriteFor(playingFavoriteTarget(),true);return;}if(!entries.isEmpty())toggleFavoriteFor(entries.get(browseIndex),false);}
    private void togglePlayingFavorite(){toggleFavoriteFor(playingFavoriteTarget(),true);}
    private boolean matchesFilter(Playlist.Entry row){return favoritesOnly?favorites.contains(row.identity()):categoryFilter.isEmpty()||categoryFilter.equalsIgnoreCase(row.group);}
    private void persistFilter(){getPreferences(MODE_PRIVATE).edit().putString("catalog-filter",favoritesOnly?"favorites":categoryFilter.isEmpty()?"all":"group:"+categoryFilter).apply();}
    private void showFavorites(boolean only){String key=selectedIdentity();favoritesOnly=only;categoryFilter="";persistFilter();rebuildView(key,0);}
    private void chooseCategory(String value){String key=selectedIdentity();favoritesOnly=false;categoryFilter=value;persistFilter();rebuildView(key,0);}
    private void categoryMenu(){
        TreeMap<String,Integer> counts=new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        for(Playlist.Entry row:allEntries)counts.put(row.group,counts.getOrDefault(row.group,0)+1);
        if(!categoryFilter.isEmpty()&&!counts.containsKey(categoryFilter))counts.put(categoryFilter,0);
        final ArrayList<String> groups=new ArrayList<>(counts.keySet());String[] choices=new String[groups.size()+2];
        choices[0]="All channels ("+allEntries.size()+")";int favoriteCount=0;for(Playlist.Entry row:allEntries)if(favorites.contains(row.identity()))favoriteCount++;
        choices[1]="Favorites ★ ("+favoriteCount+")";int selected=favoritesOnly?1:0;
        for(int i=0;i<groups.size();i++){String g=groups.get(i);choices[i+2]=g+" ("+counts.get(g)+")";if(!favoritesOnly&&g.equalsIgnoreCase(categoryFilter))selected=i+2;}
        categoryDialog=new AlertDialog.Builder(this).setTitle("Channel categories").setSingleChoiceItems(choices,selected,(d,index)->{if(index==0)chooseCategory("");else if(index==1)showFavorites(true);else chooseCategory(groups.get(index-2));d.dismiss();}).setNegativeButton("Cancel",null).create();
        AlertDialog dialog=categoryDialog;dialog.setOnDismissListener(d->{if(categoryDialog==dialog)categoryDialog=null;});dialog.show();ListView chooser=dialog.getListView();if(chooser!=null){chooser.setFocusable(true);chooser.setFocusableInTouchMode(true);chooser.requestFocusFromTouch();chooser.setSelection(selected);}
    }
    private void renderVisible(){refreshInfo();int first=list.getFirstVisiblePosition();for(int i=0;i<list.getChildCount();i++){int p=first+i;if(p>=0&&p<entries.size())adapter.paint((TextView)list.getChildAt(i),p);}}
    private void ensureBrowseVisible(){
        if(entries.isEmpty()){renderVisible();return;}
        int first=list.getFirstVisiblePosition(),last=list.getLastVisiblePosition(),height=list.getHeight();
        if(list.getChildCount()==0||browseIndex<first)list.setSelectionFromTop(browseIndex,0);
        else if(browseIndex>last){list.setSelectionFromTop(browseIndex,Math.max(0,height-dp(57)));}
        else {View row=list.getChildAt(browseIndex-first);if(row!=null&&row.getBottom()>height)list.setSelectionFromTop(browseIndex,Math.max(0,height-row.getHeight()));}
        renderVisible();list.post(()->{if(!destroyed)renderVisible();});
    }
    private void showOfficial(){
        if(startupReady)resumeSequence++;
        try{replaceCatalog(readOfficial(),"Local silent demo · Select OK to play");}
        catch(IOException e){setState("Local demo unavailable");}
    }
    private void finishStartupCatalog(){if(startupReady)return;startupReady=true;attemptResume();}
    private Playlist.Entry findByIdentity(String id){if(id==null||id.isEmpty())return null;for(Playlist.Entry row:allEntries)if(!row.sample&&row.identity().equals(id))return row;return null;}
    private void attemptResume(){
        if(!resumePending||!startupReady||!surfaceReady||!foreground||destroyed)return;
        resumePending=false;
        if(!resumeEnabled||current!=null)return;
        android.content.SharedPreferences prefs=getPreferences(MODE_PRIVATE);
        String id=prefs.getString("last-rendered-channel",null);if(id==null)return;
        Playlist.Entry row=findByIdentity(id);
        if(row==null){setState("Last channel is not in this catalog · choose OK");return;}
        int index=-1;for(int i=0;i<entries.size();i++)if(entries.get(i).identity().equals(id)){index=i;break;}
        if(index>=0){browseIndex=index;ensureBrowseVisible();}
        if(id.equals(prefs.getString("resume-blocked-channel",null))){setState("Last channel needs manual retry · choose OK");return;}
        // Persist the guard before beginning automatic playback. A killed/stalled process
        // cannot loop the same failed source on the next launch.
        final long request=++resumeSequence;
        work.execute(()->{
            boolean saved=prefs.edit().putString("resume-blocked-channel",id).commit();
            ui.post(()->{
                if(!saved||destroyed||!foreground||!surfaceReady||!resumeEnabled||current!=null||resumeSequence!=request)return;
                Playlist.Entry ready=findByIdentity(id);if(ready==null)return;
                int selected=-1;for(int i=0;i<entries.size();i++)if(entries.get(i).identity().equals(id)){selected=i;break;}
                selectEntry(ready,selected);
            });
        });
    }
    private void rememberRendered(Playlist.Entry row){
        if(row.sample||findByIdentity(row.identity())==null)return;
        getPreferences(MODE_PRIVATE).edit().putString("last-rendered-channel",row.identity()).remove("resume-blocked-channel").apply();
    }
    private void blockResumeOnFailure(Playlist.Entry row){
        android.content.SharedPreferences prefs=getPreferences(MODE_PRIVATE);
        if(row.identity().equals(prefs.getString("last-rendered-channel",null)))prefs.edit().putString("resume-blocked-channel",row.identity()).apply();
    }
    private void toggleResume(){
        resumeSequence++;resumeEnabled=!resumeEnabled;getPreferences(MODE_PRIVATE).edit().putBoolean("resume-last-enabled",resumeEnabled).apply();
        transientState("Resume last channel "+(resumeEnabled?"on":"off")+" · applies next launch");
    }
    private void refreshCatalog(){
        if(refreshRunning)return;if(startupReady)resumeSequence++;refreshRunning=true;setState("Refreshing local channels.m3u…");
        work.execute(()->{
            try{List<Playlist.Entry> parsed=catalog.refresh();
                ui.post(()->{if(destroyed)return;refreshRunning=false;hasLocalCatalog=true;replaceCatalog(parsed,"Refreshed "+parsed.size()+" channels · playback unchanged");finishStartupCatalog();});
            }catch(Exception e){
                ui.post(()->{if(destroyed)return;refreshRunning=false;setState("Refresh failed · previous list kept · place channels.m3u in app files");finishStartupCatalog();});
            }
        });
    }
    private void select(int index){
        if(index<0||index>=entries.size())return;selectEntry(entries.get(index),index);
    }
    private void selectEntry(Playlist.Entry entry,int index){
        cancelQualityCheck();resumeSequence++;resumePending=false;current=entry;activeIndex=index;starts++;pendingOpen=true;
        renderVisible();
        if(surfaceReady)openCurrent();else setState("Waiting for video surface…");
    }
    private boolean active(PlaybackJob job){return !destroyed&&activeJob==job&&generation==job.token&&!job.canceled.get();}
    private void openCurrent(){openCurrent(null);}
    private void openCurrent(HlsQuality.Choice chosen){
        cancelQualityCheck();if(current==null||!surfaceReady||destroyed)return;
        pendingOpen=false;releasePlayer();final long token=++generation;
        prepared=false;rendered=false;paused=false;buffering=false;videoWidth=videoHeight=0;activeQualityLabel=qualityMode==HlsQuality.Mode.AUTO?"Auto":"Checking offered HLS variants";setState("Opening: "+current.title);
        PlaybackJob job=new PlaybackJob(token,current,surface.getHolder(),chosen);
        activeJob=job;prepareWorkers.getQueue().clear();prepareWorkers.execute(job);job.armDeadline();
    }
    private final class PlaybackJob implements Runnable{
        final long token;final Playlist.Entry item;final SurfaceHolder holder;final HlsQuality.Mode mode;final HlsQuality.Choice forcedChoice;volatile HlsQuality.Choice resolvedChoice;
        final AtomicBoolean canceled=new AtomicBoolean(),releaseScheduled=new AtomicBoolean();
        final Object apiLock=new Object();volatile boolean setupDone;boolean permit;
        MediaPlayer mp;long deadlineEpoch;volatile float appliedVolume=Float.NaN;
        final AtomicLong captionEpoch=new AtomicLong();
        final AtomicBoolean captionScanRunning=new AtomicBoolean();
        volatile List<CaptionSupport.Track> captionTracks=Collections.emptyList();
        volatile CaptionSupport.Track selectedCaption;
        volatile boolean captionMenuRequested;
        boolean captionInitialized;
        int nativeCaptionIndex=-1;
        PlaybackJob(long t,Playlist.Entry i,SurfaceHolder h,HlsQuality.Choice chosen){token=t;item=i;holder=h;mode=qualityMode;forcedChoice=chosen;}
        void cancel(){canceled.set(true);if(setupDone)scheduleRelease();}
        void scheduleRelease(){
            if(!releaseScheduled.compareAndSet(false,true))return;
            controlWorkers.execute(()->{synchronized(apiLock){try{if(mp!=null){synchronized(surfaceLock){if(surfaceOwner==this){try{mp.setDisplay(null);}catch(Exception ignored){}surfaceOwner=null;}}mp.release();}}catch(Exception ignored){}finally{if(permit){nativeSlots.release();permit=false;}}}});
        }
        void armDeadline(){
            long deadline=++deadlineEpoch;
            ui.postDelayed(()->{if(active(this)&&deadlineEpoch==deadline&&!rendered&&!paused)markFailure("Playback timeout ("+firstFrameSeconds+"s)",true);},firstFrameSeconds*1000L);
        }
        void markFailure(String message,boolean timeout){
            if(!active(this))return;
            AvailabilityState a=availabilityFor(item.uri);a.playbackError(System.currentTimeMillis(),timeout);blockResumeOnFailure(item);
            releasePlayer();setState(message+" · OK to retry");renderVisible();refreshSummary();
            ui.postDelayed(()->{if(!destroyed){renderVisible();refreshSummary();}},AvailabilityState.GRAY_TTL+50);
        }
        void fail(String message){ui.post(()->markFailure(message,false));}
        void scanCaptionTracks(boolean openMenu){
            if(openMenu)captionMenuRequested=true;
            if(!captionScanRunning.compareAndSet(false,true))return;
            controlWorkers.execute(()->{
                try{synchronized(apiLock){if(!canceled.get()&&mp!=null)captionTracks=CaptionSupport.tracks(mp.getTrackInfo());}}
                catch(Exception ignored){captionTracks=Collections.emptyList();}
                finally{captionScanRunning.set(false);ui.post(()->{if(!active(this))return;
                    if(!captionInitialized){captionInitialized=true;chooseCaption(CaptionSupport.preferred(captionTracks,captionPreference),false);}
                    if(captionMenuRequested){captionMenuRequested=false;showCaptionMenu(this);}
                });}
            });
        }
        void chooseCaption(CaptionSupport.Track desired,boolean announce){
            final long epoch=captionEpoch.incrementAndGet();selectedCaption=null;clearCaption();
            if(desired==null&&captionTracks.isEmpty()&&nativeCaptionIndex<0){if(announce)transientState(captionPreference.equals("off")?"Subtitles off":"Requested source caption not available");return;}
            controlWorkers.execute(()->{synchronized(apiLock){
                if(canceled.get()||mp==null||captionEpoch.get()!=epoch)return;
                try{
                    if(nativeCaptionIndex>=0){try{mp.deselectTrack(nativeCaptionIndex);}catch(Exception ignored){}nativeCaptionIndex=-1;}
                    for(int type:new int[]{MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_TIMEDTEXT,MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_SUBTITLE})try{int selected=mp.getSelectedTrack(type);if(selected>=0)mp.deselectTrack(selected);}catch(Exception ignored){}
                    if(desired!=null&&desired.supported){selectedCaption=desired;mp.selectTrack(desired.index);nativeCaptionIndex=desired.index;}
                    if(announce)ui.post(()->{if(active(this)&&captionEpoch.get()==epoch)transientState(desired==null?(captionPreference.equals("off")?"Subtitles off":"Requested source caption not available"):"Source subtitles · "+desired.languageName());});
                }catch(Exception e){selectedCaption=null;nativeCaptionIndex=-1;ui.post(()->{if(active(this)&&captionEpoch.get()==epoch){clearCaption();if(announce)transientState("Source subtitle track unavailable");}});}
            }});
        }
        @Override public void run(){
            try{
                HlsQuality.Choice choice=forcedChoice!=null?forcedChoice:HlsQuality.resolve(item.uri,mode,canceled);resolvedChoice=choice;
                if(canceled.get())return;
                ui.post(()->{if(active(this)){activeQualityLabel=choice.label;setState("Opening: "+item.title+" · "+activeQualityLabel);}});
                while(!canceled.get()&&!permit)permit=nativeSlots.tryAcquire(100,TimeUnit.MILLISECONDS);
                if(canceled.get())return;
                MediaPlayer p=new MediaPlayer();mp=p;
                p.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MOVIE).build());
                
                p.setOnTimedTextListener((m,text)->{CaptionSupport.Track selected=selectedCaption;long epoch=captionEpoch.get();String value=text==null?"":text.getText();ui.post(()->{if(selected!=null&&selected==selectedCaption&&selected.type==MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_TIMEDTEXT)showCaption(this,epoch,value,15000);});});
                if(Build.VERSION.SDK_INT>=28)p.setOnSubtitleDataListener((m,data)->{
                    CaptionSupport.Track selected=selectedCaption;long epoch=captionEpoch.get();
                    if(selected==null||selected.index!=data.getTrackIndex()||!"text/vtt".equals(selected.mime))return;
                    String value=CaptionSupport.webVtt(data.getData());long duration=data.getDurationUs()/1000;
                    controlWorkers.execute(()->{synchronized(apiLock){if(canceled.get()||captionEpoch.get()!=epoch)return;long delay=0;
                        try{long delta=data.getStartTimeUs()/1000-m.getCurrentPosition();if(delta>0&&delta<5000)delay=delta;}catch(Exception ignored){}
                        ui.postDelayed(()->showCaption(this,epoch,value,duration),delay);
                    }});
                },ui);
                p.setOnPreparedListener(m->controlWorkers.execute(()->{synchronized(apiLock){
                    if(canceled.get())return;
                    try{int w=m.getVideoWidth(),h=m.getVideoHeight();
                        synchronized(surfaceLock){
                            if(canceled.get())return;
                            if(surfaceOwner!=null&&surfaceOwner!=this){try{surfaceOwner.mp.setDisplay(null);}catch(Exception ignored){}surfaceOwner=null;}
                            m.setDisplay(holder);m.setVideoScalingMode(MediaPlayer.VIDEO_SCALING_MODE_SCALE_TO_FIT);m.setScreenOnWhilePlaying(true);surfaceOwner=this;
                        }
                        if(canceled.get())return;try{float gain=appMuted?0f:1f;m.setVolume(gain,gain);appliedVolume=gain;}catch(Exception ignored){appliedVolume=Float.NaN;}m.start();
                        ui.post(()->{if(active(this)){player=m;prepared=true;videoWidth=w;videoHeight=h;if(appliedVolume!=(appMuted?0f:1f))applyAppVolume(appMuted,false);layoutVideo();if(rendered)transientState(forcedChoice!=null?"Applied "+activeQualityLabel+" · actual "+w+"×"+h:item.title+" · "+w+"×"+h+" · "+activeQualityLabel);else setState("Waiting for picture · "+item.title);}});
                    }catch(Exception e){fail("Cannot start this item");}
                }}));
                p.setOnVideoSizeChangedListener((m,w,h)->ui.post(()->{if(active(this)){videoWidth=w;videoHeight=h;layoutVideo();}}));
                p.setOnInfoListener((m,what,extra)->{ui.post(()->{if(!active(this))return;if(what==MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START){rendered=true;deadlineEpoch++;if(!captionInitialized)scanCaptionTracks(false);AvailabilityState a=availabilityFor(item.uri);a.playbackSuccess();rememberRendered(item);renderVisible();refreshSummary();updateBadge();startRx();transientState((forcedChoice!=null?"Applied "+activeQualityLabel+" · actual "+videoWidth+"×"+videoHeight:item.title+" · "+videoWidth+"×"+videoHeight+" · "+activeQualityLabel));}else if(what==MediaPlayer.MEDIA_INFO_BUFFERING_START){buffering=true;setState("Buffering · "+item.title);}else if(what==MediaPlayer.MEDIA_INFO_BUFFERING_END){buffering=false;if(prepared&&!paused&&rendered&&state.getText().toString().startsWith("Buffering"))hideState();}});return true;});
                p.setOnErrorListener((m,what,extra)->{fail("Cannot play this item · "+what+"/"+extra);return true;});
                p.setOnCompletionListener(m->ui.post(()->{if(active(this)){paused=true;clearCaption();stopRx();setState("Playback ended · OK to replay");}}));
                if(item.sample){try(AssetFileDescriptor a=getAssets().openFd(item.uri)){p.setDataSource(a.getFileDescriptor(),a.getStartOffset(),a.getLength());}p.setLooping(true);}
                else if(item.uri.startsWith("content://"))p.setDataSource(PlayerActivity.this,Uri.parse(item.uri));
                else if(Playlist.allowedHttps(choice.url))p.setDataSource(choice.url);
                else throw new IOException("Unsupported URI");
                if(!canceled.get())p.prepareAsync();
            }catch(Exception e){if(!canceled.get())fail("Cannot open this item");}
            finally{setupDone=true;if(canceled.get())scheduleRelease();}
        }
        void applyAppVolume(boolean muted,boolean announce){
            controlWorkers.execute(()->{synchronized(apiLock){
                if(canceled.get()||mp==null)return;try{float gain=appMuted?0f:1f;mp.setVolume(gain,gain);appliedVolume=gain;ui.post(()->{if(active(this)){updateBadge();}});}
                catch(Exception e){appliedVolume=Float.NaN;ui.post(()->{if(active(this)){updateBadge();if(announce)transientState("App mute unavailable on this player");}});}
            }});
        }
        void setPaused(boolean pause){controlWorkers.execute(()->{synchronized(apiLock){if(canceled.get()||mp==null)return;try{if(pause)mp.pause();else mp.start();}catch(Exception e){fail("Cannot change playback");}}});}
    }
    private void releasePlayer(){generation++;PlaybackJob old=activeJob;activeJob=null;player=null;prepared=false;rendered=false;buffering=false;stopRx();updateBadge();clearCaption();if(old!=null)old.cancel();}
    private void togglePlay(){if(activeJob==null){if(current!=null)openCurrent();return;}if(!prepared)return;
        paused=!paused;activeJob.setPaused(paused);if(paused){clearCaption();stopRx();}else startRx();if(paused)setState("Paused · "+current.title);else{hideState();if(!rendered)activeJob.armDeadline();}
    }
    @Override public void surfaceCreated(SurfaceHolder h){surfaceReady=true;if(pendingOpen&&current!=null&&player==null)openCurrent();else attemptResume();}
    @Override public void surfaceChanged(SurfaceHolder h,int format,int w,int he){}
    @Override public void surfaceDestroyed(SurfaceHolder h){surfaceReady=false;releasePlayer();}
    private void pick(int request){Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE);i.setType(request==PICK_PLAYLIST?"*/*":"video/*");i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);try{startActivityForResult(i,request);}catch(ActivityNotFoundException e){setState("No document picker installed");}}
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);if(result!=RESULT_OK||data==null||data.getData()==null)return;Uri uri=data.getData();if(!"content".equals(uri.getScheme()))return;
        boolean persisted=false;try{getContentResolver().takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION);persisted=true;}catch(Exception ignored){}
        if(request==PICK_PLAYLIST)loadPlaylist(uri,persisted);
        else if(request==PICK_VIDEO){String title="Local video";try(Cursor c=getContentResolver().query(uri,new String[]{OpenableColumns.DISPLAY_NAME},null,null,null)){if(c!=null&&c.moveToFirst())title=c.getString(0);}catch(Exception ignored){}if(title==null||title.isEmpty())title="Local video";if(title.length()>160)title=title.substring(0,160);Playlist.Entry row=new Playlist.Entry(title,uri.toString(),false);allEntries.add(row);favoritesOnly=false;categoryFilter="";persistFilter();rebuildView(row.identity(),allEntries.size()-1);}
    }
    private void loadPlaylist(Uri uri,boolean persist){
        if(startupReady)resumeSequence++;
        setState("Reading local playlist…");work.execute(()->{
            try(InputStream in=getContentResolver().openInputStream(uri);Reader r=new InputStreamReader(in,StandardCharsets.UTF_8)){
                List<Playlist.Entry> imported=Playlist.parse(r);
                ui.post(()->{if(destroyed)return;replaceCatalog(imported,"Imported "+imported.size()+" HTTPS entries · choose OK to play");if(persist)getPreferences(MODE_PRIVATE).edit().putString("playlist-uri",uri.toString()).apply();finishStartupCatalog();});
            }catch(Exception e){ui.post(()->{if(!destroyed){setState("Playlist unavailable or has no supported HTTPS entries");finishStartupCatalog();}});}
        });
    }
    private void openFallback(String pkg){
        if(current!=null&&!current.sample){
            Intent i=new Intent(Intent.ACTION_VIEW).setPackage(pkg).setDataAndType(Uri.parse(current.uri),"video/*");
            if(current.uri.startsWith("content://"))i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            try{startActivity(i);return;}catch(Exception ignored){}
        }
        Intent launcher=getPackageManager().getLeanbackLaunchIntentForPackage(pkg);if(launcher==null)launcher=getPackageManager().getLaunchIntentForPackage(pkg);
        if(launcher!=null){try{startActivity(launcher);return;}catch(Exception ignored){}}
        setState("Requested app is not installed or cannot open this item");
    }
    private AvailabilityState availabilityFor(String uri){
        AvailabilityState a=availability.get(uri);if(a==null){a=new AvailabilityState();availability.put(uri,a);}return a;
    }
    private void moveBrowse(int delta){
        if(entries.isEmpty())return;
        browseIndex=Math.max(0,Math.min(entries.size()-1,browseIndex+delta));
        ensureBrowseVisible();refreshSummary();
    }
    private void timeoutMenu(){
        String[] choices={"15 seconds","20 seconds (default)","30 seconds","40 seconds"};int[] seconds={15,20,30,40};int selected=0;for(int i=0;i<seconds.length;i++)if(firstFrameSeconds==seconds[i])selected=i;
        timeoutDialog=new AlertDialog.Builder(this).setTitle("Wait for first video frame").setSingleChoiceItems(choices,selected,(d,index)->{firstFrameSeconds=seconds[index];getPreferences(MODE_PRIVATE).edit().putInt("first-frame-seconds",firstFrameSeconds).apply();if(activeJob!=null&&!rendered&&!paused)activeJob.armDeadline();d.dismiss();}).setNegativeButton("Cancel",null).create();
        AlertDialog dialog=timeoutDialog;dialog.setOnDismissListener(d->{if(timeoutDialog==dialog)timeoutDialog=null;});dialog.show();ListView chooser=dialog.getListView();if(chooser!=null){chooser.setFocusable(true);chooser.setFocusableInTouchMode(true);chooser.requestFocusFromTouch();chooser.setSelection(selected);}
    }
    private String qualityName(){return qualityMode==HlsQuality.Mode.SAVER?"Data saver":qualityMode==HlsQuality.Mode.QUALITY?"Quality":"Auto";}
    private void qualityMenu(){
        String[] choices={"Auto · original source","Data saver · lowest safe offered video variant","Quality · highest safe offered video variant"};
        int selected=qualityMode==HlsQuality.Mode.SAVER?1:qualityMode==HlsQuality.Mode.QUALITY?2:0;
        qualityDialog=new AlertDialog.Builder(this).setTitle("Video quality · next channel").setSingleChoiceItems(choices,selected,(d,index)->{cancelQualityCheck();qualityMode=new HlsQuality.Mode[]{HlsQuality.Mode.AUTO,HlsQuality.Mode.SAVER,HlsQuality.Mode.QUALITY}[index];getPreferences(MODE_PRIVATE).edit().putString("quality-mode",qualityMode.name()).apply();transientState(qualityName()+" · applies next playback; unsupported streams use Auto");d.dismiss();}).setNegativeButton("Cancel",null).create();
        AlertDialog dialog=qualityDialog;dialog.setOnDismissListener(d->{if(qualityDialog==dialog)qualityDialog=null;});dialog.show();ListView chooser=dialog.getListView();if(chooser!=null){chooser.setFocusable(true);chooser.setFocusableInTouchMode(true);chooser.requestFocusFromTouch();chooser.setSelection(selected);}
    }
    private void cancelQualityCheck(){qualitySequence++;if(qualityCancellation!=null)qualityCancellation.set(true);}
    private void cyclePlayingQuality(){
        cancelQualityCheck();
        qualityMode=qualityMode==HlsQuality.Mode.AUTO?HlsQuality.Mode.SAVER:qualityMode==HlsQuality.Mode.SAVER?HlsQuality.Mode.QUALITY:HlsQuality.Mode.AUTO;
        getPreferences(MODE_PRIVATE).edit().putString("quality-mode",qualityMode.name()).apply();
        PlaybackJob job=activeJob;HlsQuality.Mode desired=qualityMode;
        if(job==null||!rendered||job.resolvedChoice==null){transientState(qualityName()+" · applies next playback");return;}
        final long seq=++qualitySequence;AtomicBoolean stop=new AtomicBoolean();qualityCancellation=stop;
        transientState(qualityName()+" · checking current channel");
        qualityWorker.getQueue().clear();qualityWorker.execute(()->{
            HlsQuality.Choice choice=HlsQuality.resolve(job.item.uri,desired,stop);
            ui.post(()->{
                if(stop.get()||qualitySequence!=seq||!active(job)||qualityMode!=desired||current==null||!current.identity().equals(job.item.identity()))return;
                HlsQuality.Choice previous=job.resolvedChoice;
                if(previous!=null&&previous.url.equals(choice.url)){
                    job.resolvedChoice=choice;activeQualityLabel=choice.label;updateBadge();transientState(desired==HlsQuality.Mode.AUTO?"Auto · unchanged stream":choice.selected?choice.label+" · same offered variant · unchanged stream":qualityName()+" not applied · "+choice.label+" · unchanged stream");return;
                }
                starts++;openCurrent(choice);setState("Switching current channel · "+choice.label);
            });
        });
    }
    private void zapChannel(int delta){
        if(current==null||allEntries.isEmpty())return;
        List<Playlist.Entry> scope=entries;int pos=-1;
        for(int i=0;i<scope.size();i++)if(scope.get(i).identity().equals(current.identity())){pos=i;break;}
        if(pos<0){scope=allEntries;for(int i=0;i<scope.size();i++)if(scope.get(i).identity().equals(current.identity())){pos=i;break;}}
        if(scope.isEmpty())return;
        int next=pos<0?(delta>0?0:scope.size()-1):(pos+delta+scope.size())%scope.size();
        Playlist.Entry target=scope.get(next);
        if(target.identity().equals(current.identity())){transientState("Only one channel in this list");return;}
        String wrap=pos>=0&&pos+delta<0?"Wrapped to last · ":pos>=0&&pos+delta>=scope.size()?"Wrapped to first · ":"";
        int visible=-1;for(int i=0;i<entries.size();i++)if(entries.get(i).identity().equals(target.identity())){visible=i;break;}
        if(visible>=0){browseIndex=visible;ensureBrowseVisible();}
        selectEntry(target,visible);if(!wrap.isEmpty())setState(wrap+target.title);
    }
    private void pageBrowse(int direction){
        if(entries.isEmpty())return;int visible=0,height=list.getHeight();
        for(int i=0;i<list.getChildCount();i++){View child=list.getChildAt(i);if(child.getTop()>=0&&child.getBottom()<=height)visible++;}
        moveBrowse(direction*Math.max(1,visible));
    }
    private boolean dialogOpen(){return menuDialog!=null||fitDialog!=null||timeoutDialog!=null||categoryDialog!=null||qualityDialog!=null||captionDialog!=null;}
    private String captionName(){
        CaptionSupport.Track selected=activeJob==null?null:activeJob.selectedCaption;
        if(selected!=null)return selected.languageName();
        if("off".equals(captionPreference))return "Off";
        return "en".equals(captionPreference)?"English (if offered)":"zh".equals(captionPreference)?"中文 (if offered)":captionPreference+" (if offered)";
    }
    private void subtitleMenu(){
        if(activeJob!=null&&prepared){activeJob.scanCaptionTracks(true);return;}
        showCaptionMenu(null);
    }
    private void showCaptionMenu(PlaybackJob job){
        if(destroyed||job!=null&&!active(job))return;
        List<CaptionSupport.Track> tracks=job==null?Collections.emptyList():job.captionTracks;
        ArrayList<String> choices=new ArrayList<>();
        choices.add("Off");choices.add("English"+(CaptionSupport.preferred(tracks,"en")==null?" · not offered":""));
        choices.add("中文"+(CaptionSupport.preferred(tracks,"zh")==null?" · not offered":""));
        if(tracks.isEmpty())choices.add("No publisher subtitle track detected");else for(CaptionSupport.Track t:tracks)choices.add(t.label());
        int selected=captionPreference.equals("en")?1:captionPreference.equals("zh")?2:0;
        if(job!=null&&job.selectedCaption!=null&&!CaptionSupport.languageKey(job.selectedCaption.language).equals(captionPreference))for(int i=0;i<tracks.size();i++)if(tracks.get(i).index==job.selectedCaption.index)selected=i+3;
        captionDialog=new AlertDialog.Builder(this).setTitle("Publisher subtitles · source only").setSingleChoiceItems(choices.toArray(new String[0]),selected,(d,index)->{
            if(index>=3&&tracks.isEmpty()){transientState("No publisher subtitle track on current source");d.dismiss();return;}
            CaptionSupport.Track desired=index==0?null:index==1?CaptionSupport.preferred(tracks,"en"):index==2?CaptionSupport.preferred(tracks,"zh"):tracks.get(index-3);
            if(desired!=null&&!desired.supported){transientState("This source caption format is unsupported");d.dismiss();return;}
            String pref=index==0?"off":index==1?"en":index==2?"zh":CaptionSupport.languageKey(desired.language);
            if(pref.equals("und"))pref="off";
            captionPreference=pref;getPreferences(MODE_PRIVATE).edit().putString("caption-language",pref).apply();
            if(job!=null&&active(job))job.chooseCaption(desired,true);else{clearCaption();transientState("Caption preference saved · applies when a publisher offers it");}
            d.dismiss();
        }).setNegativeButton("Cancel",null).create();
        AlertDialog dialog=captionDialog;dialog.setOnDismissListener(d->{if(captionDialog==dialog)captionDialog=null;});dialog.show();ListView l=dialog.getListView();if(l!=null){l.setFocusable(true);l.setFocusableInTouchMode(true);l.requestFocusFromTouch();l.setSelection(selected);}
    }
    private void menu(){
        String[] choices={"Refresh channel list · channels.m3u",favoriteLabel(hidden?playingFavoriteTarget():entries.isEmpty()?null:entries.get(browseIndex),hidden),favoritesOnly?"Show all channels":"Show favorites ★","TV screen fit · "+safePercent+"%","Playback timeout · "+firstFrameSeconds+"s","Channel categories · "+(favoritesOnly?"Favorites":categoryFilter.isEmpty()?"All":categoryFilter),"Resume last channel · "+(resumeEnabled?"On":"Off"),"Video quality (*) · "+qualityName(),"Fullscreen channel name · "+(badgeEnabled?"On":"Off"),"Publisher subtitles · "+captionName(),favoriteLabel(playingFavoriteTarget(),true),(appMuted?"Unmute (0) · 静音中":"Mute (0) · 声音开启"),"Show local demo list","Local silent 720p test","Import authorized M3U playlist","Open local video","Play / Pause",hidden?"Show channel list":"Fullscreen / hide list","Playback status","Open selected in VLC","Open selected in Kodi","Playlist import help","About availability","Exit"};
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Zapper TV").setItems(choices,(d,w)->{
            int action=w==1?14:w==2?13:w==3?15:w==4?16:w==5?17:w==6?18:w==7?19:w==8?20:w==9?21:w==10?22:w==11?23:w>11?w-11:w;
            switch(action){case 0:refreshCatalog();break;case 1:showOfficial();break;case 2:selectEntry(Playlist.sample(),-1);break;case 3:pick(PICK_PLAYLIST);break;case 4:pick(PICK_VIDEO);break;case 5:togglePlay();break;case 6:togglePanel();break;
                case 7:new AlertDialog.Builder(this).setTitle("Native playback").setMessage((current==null?"No item selected":current.title)+"\n"+videoWidth+"×"+videoHeight+"\nPrepared: "+prepared+" · Video rendering: "+rendered+"\nQuality: "+activeQualityLabel+"\nNative Android MediaPlayer / SurfaceView").setPositiveButton("OK",null).show();break;
                case 8:openFallback("org.videolan.vlc");break;case 9:openFallback("org.xbmc.kodi");break;case 10:new AlertDialog.Builder(this).setTitle("Import playlists").setMessage("Use a playlist you are authorized to access. Download a remote M3U with your browser, then import the file via Menu, or copy it into app-specific storage as channels.m3u and use Refresh. HTTPS entries only. No built-in streaming catalog.").setPositiveButton("OK",null).show();break;case 11:new AlertDialog.Builder(this).setTitle("Availability").setMessage("Gray denotes a temporary playback failure or timeout. Select again to retry. No background channel probing is performed.").setPositiveButton("OK",null).show();break;case 12:finish();break;case 13:showFavorites(!favoritesOnly);break;case 14:toggleFavorite();break;case 15:screenFitMenu();break;case 16:timeoutMenu();break;case 17:categoryMenu();break;case 18:toggleResume();break;case 19:qualityMenu();break;case 20:toggleBadge();break;case 21:subtitleMenu();break;case 22:togglePlayingFavorite();break;case 23:toggleMute();break;
            }
        }).setNegativeButton("Cancel",null).create();
        menuDialog=dialog;dialog.setOnDismissListener(d->{if(menuDialog==dialog)menuDialog=null;});
        dialog.show();ListView menuList=dialog.getListView();
        if(menuList!=null){menuList.setFocusable(true);menuList.setFocusableInTouchMode(true);menuList.requestFocusFromTouch();menuList.setSelection(0);}
    }
    @Override public boolean dispatchKeyEvent(KeyEvent e){
        int k=e.getKeyCode();
        if(k==KeyEvent.KEYCODE_0||k==KeyEvent.KEYCODE_NUMPAD_0){
            if(dialogOpen())return super.dispatchKeyEvent(e);
            if(e.getAction()==KeyEvent.ACTION_UP&&e.getRepeatCount()==0){long now=SystemClock.uptimeMillis();if(now-lastMuteAt>=250){lastMuteAt=now;toggleMute();}}
            return true;
        }
        if(k==KeyEvent.KEYCODE_STAR||k==KeyEvent.KEYCODE_NUMPAD_MULTIPLY){
            if(dialogOpen())return super.dispatchKeyEvent(e);
            if(e.getAction()==KeyEvent.ACTION_UP&&e.getRepeatCount()==0){long now=SystemClock.uptimeMillis();if(now-lastStarAt>=250){lastStarAt=now;cyclePlayingQuality();}}
            return true;
        }
        if(k==KeyEvent.KEYCODE_POUND||k==KeyEvent.KEYCODE_BOOKMARK||k==KeyEvent.KEYCODE_PROG_RED){
            if(dialogOpen())return super.dispatchKeyEvent(e);
            if(e.getAction()==KeyEvent.ACTION_UP&&e.getRepeatCount()==0){long now=SystemClock.uptimeMillis();if(now-lastPoundAt>=250){lastPoundAt=now;toggleFavorite();}}
            return true;
        }
        if(k==KeyEvent.KEYCODE_DPAD_LEFT||k==KeyEvent.KEYCODE_DPAD_RIGHT){
            if(dialogOpen())return super.dispatchKeyEvent(e);
            if(e.getAction()==KeyEvent.ACTION_UP&&e.getRepeatCount()==0){long now=SystemClock.uptimeMillis();int direction=k==KeyEvent.KEYCODE_DPAD_LEFT?-1:1;
                if(hidden){if(now-lastZapAt>=220){lastZapAt=now;zapChannel(direction);}}
                else if(now-lastPageAt>=220){lastPageAt=now;pageBrowse(direction);}
            }return true;
        }
        if(k==KeyEvent.KEYCODE_PROG_GREEN){if(e.getAction()==KeyEvent.ACTION_UP){showFavorites(!favoritesOnly);if(hidden)togglePanel();}return true;}
        if((k==KeyEvent.KEYCODE_DPAD_UP||k==KeyEvent.KEYCODE_DPAD_DOWN||k==KeyEvent.KEYCODE_PAGE_UP||k==KeyEvent.KEYCODE_PAGE_DOWN||k==KeyEvent.KEYCODE_CHANNEL_UP||k==KeyEvent.KEYCODE_CHANNEL_DOWN)){
            if(e.getAction()==KeyEvent.ACTION_DOWN){
                long now=SystemClock.uptimeMillis();
                if(e.getRepeatCount()==0||now-lastMoveAt>=55){
                    int delta=(k==KeyEvent.KEYCODE_DPAD_UP||k==KeyEvent.KEYCODE_PAGE_UP||k==KeyEvent.KEYCODE_CHANNEL_UP)?-1:1;
                    if(hidden){hidden=false;overlayMode=true;layoutVideo();}
                    moveBrowse(delta);lastMoveAt=now;
                }
            }return true;
        }
        if(!hidden&&(k==KeyEvent.KEYCODE_DPAD_CENTER||k==KeyEvent.KEYCODE_ENTER||k==KeyEvent.KEYCODE_NUMPAD_ENTER)){
            if(e.getAction()==KeyEvent.ACTION_UP)select(browseIndex);return true;
        }
        if(k==KeyEvent.KEYCODE_MENU||k==KeyEvent.KEYCODE_GUIDE||k==KeyEvent.KEYCODE_INFO){if(e.getAction()==KeyEvent.ACTION_UP)menu();return true;}
        if(k==KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE||k==KeyEvent.KEYCODE_MEDIA_PLAY||k==KeyEvent.KEYCODE_MEDIA_PAUSE){if(e.getAction()==KeyEvent.ACTION_UP)togglePlay();return true;}
        if(hidden&&(k==KeyEvent.KEYCODE_DPAD_CENTER||k==KeyEvent.KEYCODE_ENTER)){if(e.getAction()==KeyEvent.ACTION_UP)togglePanel();return true;}
        return super.dispatchKeyEvent(e);
    }
    @Override public void onBackPressed(){if(hidden){togglePanel();return;}if(current!=null){togglePanel();return;}super.onBackPressed();}
    @Override protected void onResume(){super.onResume();foreground=true;attemptResume();startRx();}
    @Override protected void onPause(){foreground=false;stopRx();clearCaption();pendingOpen=false;super.onPause();if(prepared&&activeJob!=null&&!paused){paused=true;activeJob.setPaused(true);setState("Paused");}else if(activeJob!=null&&!prepared)releasePlayer();}
    @Override protected void onDestroy(){destroyed=true;cancelQualityCheck();qualityWorker.shutdownNow();work.shutdownNow();ui.removeCallbacksAndMessages(null);releasePlayer();prepareWorkers.shutdownNow();super.onDestroy();}
    private final class Rows extends BaseAdapter{
        @Override public int getCount(){return entries.size();}
        @Override public Object getItem(int p){return entries.get(p);}
        @Override public long getItemId(int p){return p;}
        void paint(TextView t,int p){Playlist.Entry item=entries.get(p);boolean chosen=p==browseIndex,playing=p==activeIndex&&activeJob!=null;
            AvailabilityState a=availability.get(item.uri);long now=System.currentTimeMillis();boolean gray=a!=null&&a.gray(now);String hint=gray?a.hint(now):"";
            t.setText((favorites.contains(item.identity())?"★ ":"")+(playing?"▶ ":"")+(gray?"! ":"")+item.title+(gray?" · "+hint:""));
            t.setBackgroundColor(gray?(chosen?0xFF46525E:0xFF222B36):chosen?BROWSE_COLOR:playing?PLAY_COLOR:0xFF111E32);
            t.setSelected(chosen);t.setContentDescription(item.title+(chosen?", selected":"")+(playing?", playing":"")+(favorites.contains(item.identity())?", favorite":"")+(gray?", "+hint+", OK to retry":""));
            t.setTextColor(gray?0xFFD0D5DC:Color.WHITE);
        }
        @Override public View getView(int p,View v,ViewGroup parent){TextView t=v instanceof TextView?(TextView)v:new TextView(PlayerActivity.this);paint(t,p);t.setTextSize(16);t.setSingleLine(true);t.setEllipsize(android.text.TextUtils.TruncateAt.END);t.setGravity(Gravity.CENTER_VERTICAL);t.setPadding(dp(10),0,dp(6),0);t.setLayoutParams(new AbsListView.LayoutParams(-1,dp(56)));t.setFocusable(false);return t;}

    }
}
