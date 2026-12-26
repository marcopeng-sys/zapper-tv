package org.nativetv.player;
import java.io.*;
import java.net.URI;
import java.util.*;
/** Explicit, local M3U import only; no remote catalogue discovery and no directive execution. */
public final class Playlist {
    public static final int MAX_BYTES=2*1024*1024,MAX_ENTRIES=5000;
    public static final class Entry {
        public final String title,uri,id,group,description;public final boolean sample;
        public Entry(String title,String uri,boolean sample){this(title,uri,sample,null);}
        public Entry(String title,String uri,boolean sample,String id){this(title,uri,sample,id,null);}
        public Entry(String title,String uri,boolean sample,String id,String group){this(title,uri,sample,id,group,null);}
        public Entry(String title,String uri,boolean sample,String id,String group,String description){this.title=title;this.uri=uri;this.sample=sample;this.id=id;this.group=normalizeGroup(group);this.description=normalizeDescription(description);}
        public String identity(){return id!=null&&!id.trim().isEmpty()?"id:"+id.trim().toLowerCase(Locale.ROOT):uri!=null&&!uri.isEmpty()?"url:"+uri:"name:"+title.toLowerCase(Locale.ROOT);}
    }
    private Playlist(){}
    public static String normalizeGroup(String value){
        if(value==null)return "Uncategorized";
        String group=value.trim().replaceAll("\\s+"," ").replaceFirst("(?i)\\s*\\|\\s*(Nexonic|iptv-org)\\s+(community|official)\\s*$","").trim();
        if(group.isEmpty())return "Uncategorized";
        for(String known:new String[]{"News","Business","Sports","Taiwan","Weather","General","Education","Legislative","Uncategorized"})if(group.equalsIgnoreCase(known))return known;
        if(group.length()>80)group=group.substring(0,80);
        return group;
    }
    private static String normalizeDescription(String s){if(s==null)return "";s=s.replaceAll("[\\p{Cntrl}\\s]+"," ").trim();return s.length()>320?s.substring(0,320):s;}
    private static int metadataEnd(String line){boolean quoted=false;for(int i=0;i<line.length();i++){char c=line.charAt(i);if(c=='"')quoted=!quoted;else if(c==','&&!quoted)return i;}return -1;}
    private static String attribute(String meta,String key){
        java.util.regex.Matcher m=java.util.regex.Pattern.compile("(?i)(?:^|\\s)"+key+"=\"([^\"]{0,512})\"").matcher(meta);return m.find()?m.group(1):null;
    }
    private static final class BoundedReader extends FilterReader{
        int total;BoundedReader(Reader r){super(r);}
        void count(int n)throws IOException{if(n>0&&(total+=n)>MAX_BYTES)throw new IOException("Playlist size limit");}
        @Override public int read()throws IOException{int n=super.read();if(n>=0)count(1);return n;}
        @Override public int read(char[] b,int o,int n)throws IOException{int k=super.read(b,o,n);count(k);return k;}
    }
    public static Entry sample(){return new Entry("Local silent 720p / 30fps self-test","silent-720p.mp4",true);}
    public static boolean allowedHttps(String s){
        if(s==null||s.length()>8192)return false;
        try{URI u=new URI(s);return "https".equalsIgnoreCase(u.getScheme())&&u.getHost()!=null&&u.getRawUserInfo()==null&&u.getRawFragment()==null;}
        catch(Exception e){return false;}
    }
    public static List<Entry> parse(Reader input)throws IOException{
        BufferedReader r=new BufferedReader(new BoundedReader(input));ArrayList<Entry> out=new ArrayList<>();
        String line,title=null,id=null,group=null,description=null;int chars=0,records=0;
        while((line=r.readLine())!=null){
            chars+=line.length()+1;if(chars>MAX_BYTES||line.length()>8192)throw new IOException("Playlist size limit");
            line=line.trim();if(line.startsWith("\uFEFF"))line=line.substring(1).trim();if(line.isEmpty())continue;
            if(line.startsWith("#EXT-X-"))throw new IOException("HLS segment manifest is not a channel playlist");
            if(line.startsWith("#EXTINF:")){int i=metadataEnd(line);title=i>=0?line.substring(i+1).trim():null;String meta=i>=0?line.substring(0,i):line;
                id=attribute(meta,"tvg-id");group=attribute(meta,"group-title");description=attribute(meta,"tvg-description");if(description==null||description.trim().isEmpty())description=attribute(meta,"description");continue;}
            if(line.startsWith("#"))continue;
            if(++records>MAX_ENTRIES)throw new IOException("Playlist record limit");
            if(allowedHttps(line)){
                String name=title==null||title.isEmpty()?"Channel "+(out.size()+1):title;
                if(name.length()>160)name=name.substring(0,160);out.add(new Entry(name,line,false,id,group,description));
            }
            title=null;id=null;group=null;description=null;
        }
        if(out.isEmpty())throw new IOException("No supported HTTPS media entries");return out;
    }
}
