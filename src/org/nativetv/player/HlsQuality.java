package org.nativetv.player;

import java.io.*;
import java.net.*;
import java.nio.*;
import java.nio.charset.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** Conservative RFC 8216 master metadata selection; never downloads media segments. */
public final class HlsQuality {
    public enum Mode { AUTO, SAVER, QUALITY }
    public static final int MAX_MANIFEST=96*1024;
    public static final class Choice{
        public final String url,label;public final long advertisedBandwidth;public final boolean selected;
        Choice(String url,String label,long bandwidth,boolean selected){this.url=url;this.label=label;this.advertisedBandwidth=bandwidth;this.selected=selected;}
    }
    private HlsQuality(){}
    public static Choice auto(String source,String reason){return new Choice(source,reason==null?"Auto":"Auto · "+reason,0,false);}
    private static int port(URI u){return u.getPort()<0?443:u.getPort();}
    private static boolean sameOrigin(URI a,URI b){
        return a!=null&&b!=null&&"https".equalsIgnoreCase(a.getScheme())&&"https".equalsIgnoreCase(b.getScheme())&&a.getHost()!=null&&b.getHost()!=null&&a.getHost().equalsIgnoreCase(b.getHost())&&port(a)==port(b)&&b.getRawUserInfo()==null&&b.getRawFragment()==null;
    }
    private static boolean manifestPath(URI u){return u.getPath()!=null&&u.getPath().toLowerCase(Locale.ROOT).endsWith(".m3u8");}
    private static boolean manifestType(String contentType){
        String t=contentType==null?"":contentType.split(";",2)[0].trim().toLowerCase(Locale.ROOT);
        return t.equals("application/vnd.apple.mpegurl")||t.equals("application/x-mpegurl")||t.equals("audio/mpegurl")||t.equals("audio/x-mpegurl")||t.equals("application/mpegurl");
    }
    public static Choice resolve(String source,Mode mode,AtomicBoolean canceled){
        if(mode==Mode.AUTO)return auto(source,null);
        if(!Playlist.allowedHttps(source))return auto(source,"no selectable HLS variants");
        HttpURLConnection connection=null;
        try{
            URI origin=new URI(source),current=origin;
            if(!manifestPath(origin))return auto(source,"no selectable HLS variants");
            long deadline=System.nanoTime()+5_000_000_000L;
            for(int redirects=0;redirects<=2;redirects++){
                if(canceled.get()||System.nanoTime()>=deadline)return auto(source,"selection canceled or timed out");
                connection=(HttpURLConnection)current.toURL().openConnection();
                connection.setInstanceFollowRedirects(false);connection.setConnectTimeout(2500);connection.setReadTimeout(2000);
                connection.setRequestProperty("Accept","application/vnd.apple.mpegurl, application/x-mpegurl, audio/mpegurl");
                connection.setRequestProperty("Accept-Encoding","identity");
                int status=connection.getResponseCode();
                if(status>=300&&status<400){
                    String location=connection.getHeaderField("Location");
                    connection.disconnect();connection=null;
                    if(location==null||redirects==2)return auto(source,"master redirect unsupported");
                    URI next=current.resolve(location);
                    if(!sameOrigin(origin,next)||!manifestPath(next))return auto(source,"master redirect unsupported");
                    current=next;continue;
                }
                if(status!=200||!manifestType(connection.getContentType())||connection.getContentLength()>MAX_MANIFEST)return auto(source,"manifest variants unavailable");
                String enc=connection.getContentEncoding();if(enc!=null&&!enc.equalsIgnoreCase("identity"))return auto(source,"manifest encoding unsupported");
                byte[] data;
                try(InputStream in=connection.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
                    byte[] buffer=new byte[4096];int n;
                    while(!canceled.get()&&System.nanoTime()<deadline&&(n=in.read(buffer))!=-1){
                        if(n==0)continue;if(out.size()+n>MAX_MANIFEST)return auto(source,"manifest size unsupported");out.write(buffer,0,n);
                    }
                    if(canceled.get()||System.nanoTime()>=deadline)return auto(source,"selection canceled or timed out");
                    data=out.toByteArray();
                }
                String body=StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(data)).toString();
                return select(source,current.toString(),body,mode);
            }
        }catch(Exception ignored){}finally{if(connection!=null)connection.disconnect();}
        return auto(source,"manifest variants unavailable");
    }
    private static Map<String,String> attributes(String s){
        Map<String,String> out=new HashMap<>();boolean quote=false;int start=0;
        for(int i=0;i<=s.length();i++){
            if(i<s.length()&&s.charAt(i)=='"')quote=!quote;
            if(i==s.length()||s.charAt(i)==','&&!quote){
                String part=s.substring(start,i).trim();int eq=part.indexOf('=');
                if(eq<=0)return Collections.emptyMap();
                String key=part.substring(0,eq).trim(),value=part.substring(eq+1).trim();
                if(value.length()>=2&&value.startsWith("\"")&&value.endsWith("\""))value=value.substring(1,value.length()-1);
                if(out.put(key,value)!=null)return Collections.emptyMap();start=i+1;
            }
        }
        return quote?Collections.emptyMap():out;
    }
    public static Choice select(String source,String actualMaster,String body,Mode mode){
        if(mode==Mode.AUTO)return auto(source,null);
        if(body==null||body.length()>MAX_MANIFEST||!Playlist.allowedHttps(source)||!Playlist.allowedHttps(actualMaster))return auto(source,"manifest unsupported");
        try{
            URI origin=new URI(source),base=new URI(actualMaster);
            if(!sameOrigin(origin,base))return auto(source,"master origin unsupported");
            List<Choice> variants=new ArrayList<>();Map<String,String> pending=null;boolean header=false;
            for(String raw:body.split("\\r?\\n")){
                String line=raw.trim();if(line.isEmpty())continue;
                if(!header){if(!line.equals("#EXTM3U"))return auto(source,"not an HLS master");header=true;continue;}
                if(line.startsWith("#EXTINF")||line.startsWith("#EXT-X-MEDIA:")||line.startsWith("#EXT-X-SESSION-KEY:")||line.startsWith("#EXT-X-CONTENT-STEERING:")||line.startsWith("#EXT-X-DEFINE:")||line.startsWith("#EXT-X-START:"))return auto(source,"no safe self-contained variant");
                if(line.startsWith("#EXT-X-STREAM-INF:")){
                    if(pending!=null)return auto(source,"invalid master");
                    pending=attributes(line.substring("#EXT-X-STREAM-INF:".length()));
                    if(pending.isEmpty()||pending.containsKey("AUDIO")||pending.containsKey("VIDEO")||pending.containsKey("SUBTITLES")||(pending.containsKey("CLOSED-CAPTIONS")&&!"NONE".equals(pending.get("CLOSED-CAPTIONS"))))return auto(source,"alternate renditions require Auto");
                    continue;
                }
                if(line.startsWith("#"))continue;
                if(pending==null)return auto(source,"not an HLS master");
                long bitrate=Long.parseLong(pending.getOrDefault("BANDWIDTH","0"));
                String resolution=pending.getOrDefault("RESOLUTION","");
                URI offered=base.resolve(line);
                if(bitrate<=0||!sameOrigin(origin,offered)||!Playlist.allowedHttps(offered.toString()))return auto(source,"variant origin or bitrate unsupported");
                // Audio-only and variants with no explicit video resolution cannot be
                // treated as selectable TV video quality.
                if(resolution.matches("[1-9][0-9]{0,4}[xX][1-9][0-9]{0,4}")){
                    String label=(mode==Mode.SAVER?"Data saver":"Quality")+" · "+String.format(Locale.ROOT,"%.2f",bitrate/1_000_000.0)+" Mb/s advertised";
                    variants.add(new Choice(offered.toString(),label,bitrate,true));
                }
                pending=null;
            }
            if(!header||pending!=null||variants.size()<2)return auto(source,"no multiple safe video variants");
            variants.sort(Comparator.comparingLong(c->c.advertisedBandwidth));
            return mode==Mode.SAVER?variants.get(0):variants.get(variants.size()-1);
        }catch(Exception e){return auto(source,"manifest variants unavailable");}
    }
}
