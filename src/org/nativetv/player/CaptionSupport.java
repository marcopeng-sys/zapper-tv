package org.nativetv.player;

import android.media.MediaFormat;
import android.media.MediaPlayer;
import android.os.Build;
import java.nio.*;
import java.nio.charset.*;
import java.util.*;

/** Publisher-provided tracks only. Binary captions require a decoder not supplied here. */
public final class CaptionSupport {
    public static final class Track {
        public final int index,type;public final String language,mime;public final boolean supported;
        Track(int index,int type,String language,String mime,boolean supported){this.index=index;this.type=type;this.language=language;this.mime=mime;this.supported=supported;}
        public String languageName(){String normalized=languageKey(language);return normalized.equals("en")?"English":normalized.equals("zh")?"中文":language.equals("und")?"Undetermined":language;}
        public String label(){return languageName()+" · "+(type==MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_TIMEDTEXT?"Timed text":mime.isEmpty()?"Subtitle":mime)+(supported?"":" · unsupported");}
    }
    private CaptionSupport(){}
    public static List<Track> tracks(MediaPlayer.TrackInfo[] info){
        ArrayList<Track> result=new ArrayList<>();if(info==null)return result;
        for(int i=0;i<info.length;i++){
            MediaPlayer.TrackInfo item=info[i];if(item==null)continue;
            int t=item.getTrackType();
            if(t!=MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_TIMEDTEXT&&t!=MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_SUBTITLE)continue;
            String language="und",mime="";
            try{String l=item.getLanguage();if(l!=null&&!l.trim().isEmpty())language=l.trim().toLowerCase(Locale.ROOT);}catch(Exception ignored){}
            try{MediaFormat format=item.getFormat();if(format!=null&&format.containsKey(MediaFormat.KEY_MIME)){String m=format.getString(MediaFormat.KEY_MIME);if(m!=null)mime=m.toLowerCase(Locale.ROOT);}}catch(Exception ignored){}
            boolean supported=t==MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_TIMEDTEXT||(Build.VERSION.SDK_INT>=28&&"text/vtt".equals(mime));
            result.add(new Track(i,t,language,mime,supported));
        }
        return Collections.unmodifiableList(result);
    }
    public static String languageKey(String raw){
        String s=raw==null?"und":raw.toLowerCase(Locale.ROOT).replace('_','-');
        if(s.equals("en")||s.equals("eng")||s.startsWith("en-"))return "en";
        if(s.equals("zh")||s.equals("zho")||s.equals("chi")||s.equals("cmn")||s.equals("yue")||s.startsWith("zh-"))return "zh";
        return s;
    }
    public static Track preferred(List<Track> tracks,String language){
        String key=languageKey(language);for(Track t:tracks)if(t.supported&&languageKey(t.language).equals(key))return t;return null;
    }
    public static String cleanText(String value){
        if(value==null)return "";
        String s=value.replaceAll("[\\p{Cntrl}&&[^\\r\\n\\t]]","").replace("\r","").trim();
        return s.length()>500?s.substring(0,500):s;
    }
    public static String webVtt(byte[] bytes){
        if(bytes==null||bytes.length==0||bytes.length>8192)return "";
        try{
            String s=StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString();
            if(s.startsWith("\uFEFF"))s=s.substring(1);
            for(int i=0;i<s.length();i++)if(Character.isISOControl(s.charAt(i))&&s.charAt(i)!='\n'&&s.charAt(i)!='\r'&&s.charAt(i)!='\t')return "";
            StringBuilder out=new StringBuilder();boolean skip=false;
            for(String raw:s.split("\\r?\\n")){
                String line=raw.trim();
                if(line.isEmpty()){skip=false;continue;}
                if(line.startsWith("WEBVTT")||line.startsWith("X-TIMESTAMP-MAP")||line.contains("-->")||line.matches("[0-9]+"))continue;
                if(line.startsWith("NOTE")||line.equals("STYLE")||line.equals("REGION")){skip=true;continue;}
                if(skip)continue;
                line=line.replaceAll("(?i)</?(?:b|i|u|c(?:\\.[^>]+)?|ruby|rt|v(?: [^>]+)?|lang(?: [^>]+)?)>","").replaceAll("<[0-9:.]+>","");
                line=line.replace("&lt;","<").replace("&gt;",">").replace("&nbsp;"," ").replace("&amp;","&");
                if(!line.isEmpty()){if(out.length()>0)out.append('\n');out.append(line);}
                if(out.length()>500)break;
            }
            return cleanText(out.toString());
        }catch(Exception e){return "";}
    }
}
