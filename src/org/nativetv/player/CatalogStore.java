package org.nativetv.player;

import android.content.Context;
import android.util.AtomicFile;
import java.io.*;
import java.nio.*;
import java.nio.charset.*;
import java.util.*;

/** Local app-specific channel metadata; no network, no broad storage permission. */
public final class CatalogStore {
    public static final String FILE_NAME="channels.m3u";
    private static final String CACHE_NAME="last-good-catalog.m3u";
    private final Context context;
    public CatalogStore(Context context){this.context=context.getApplicationContext();}
    public File externalFile() throws IOException {
        File dir=context.getExternalFilesDir(null);
        if(dir==null)throw new IOException("App-specific storage unavailable");
        File f=new File(dir,FILE_NAME);
        if(!dir.getCanonicalFile().equals(f.getCanonicalFile().getParentFile()))throw new IOException("Invalid catalog path");
        return f;
    }
    private AtomicFile cache(){return new AtomicFile(new File(context.getFilesDir(),CACHE_NAME));}
    public List<Playlist.Entry> lastGood()throws IOException{
        try(InputStream in=cache().openRead()){return validate(readBounded(in));}
    }
    public List<Playlist.Entry> refresh()throws IOException{
        File f=externalFile();
        if(!f.isFile())throw new IOException("Catalog file missing");
        if(f.length()>Playlist.MAX_BYTES)throw new IOException("Catalog size limit");
        byte[] data;try(InputStream in=new FileInputStream(f)){data=readBounded(in);}
        List<Playlist.Entry> entries=validate(data); // all validation before touching last-good state
        AtomicFile out=cache();FileOutputStream stream=null;
        try{stream=out.startWrite();stream.write(data);stream.flush();out.finishWrite(stream);}
        catch(IOException|RuntimeException e){if(stream!=null)out.failWrite(stream);throw new IOException("Catalog cache save failed",e);}
        return entries;
    }
    public static List<Playlist.Entry> validate(byte[] data)throws IOException{
        if(data==null||data.length==0||data.length>Playlist.MAX_BYTES)throw new IOException("Catalog size limit");
        String text;
        try{text=StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(data)).toString();}
        catch(CharacterCodingException e){throw new IOException("Catalog must be UTF-8",e);}
        if(text.startsWith("\uFEFF"))text=text.substring(1);
        BufferedReader r=new BufferedReader(new StringReader(text));String line;
        boolean header=false;int urls=0;Set<String> seen=new HashSet<>();
        while((line=r.readLine())!=null){
            line=line.trim();if(line.isEmpty())continue;
            if(!header){if(!line.startsWith("#EXTM3U"))throw new IOException("M3U header required");header=true;continue;}
            if(line.startsWith("#EXT-X-"))throw new IOException("HLS segment manifest is not a channel list");
            if(line.startsWith("#"))continue;
            if(!Playlist.allowedHttps(line)||!seen.add(line)||++urls>Playlist.MAX_ENTRIES)throw new IOException("Invalid or duplicate channel entry");
        }
        List<Playlist.Entry> parsed=Playlist.parse(new StringReader(text));
        if(!header||urls==0||parsed.size()!=urls)throw new IOException("Invalid catalog");
        return parsed;
    }
    private static byte[] readBounded(InputStream in)throws IOException{
        ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] buffer=new byte[8192];int n,total=0;
        while((n=in.read(buffer))!=-1){if(n==0)continue;if((total+=n)>Playlist.MAX_BYTES)throw new IOException("Catalog size limit");out.write(buffer,0,n);}
        return out.toByteArray();
    }
}
