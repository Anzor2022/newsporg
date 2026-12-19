package ru.newsoverlay.app;
import android.graphics.*;
import android.text.Html;
import android.util.Xml;
import org.xmlpull.v1.XmlPullParser;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.text.*;
import java.util.*;
import java.util.regex.*;

final class Feeds {
    static final class Item {
        final Catalog.Source source;
        String title="", link="", image="", description="";
        long time=0;
        Item(Catalog.Source source){this.source=source;}
        String key(){return title.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]","");}
    }
    static String https(String base,String raw){
        if(raw==null || raw.trim().isEmpty())return "";
        try {
            URL u=new URL(new URL(base),raw.trim());
            if(!"https".equalsIgnoreCase(u.getProtocol()) || u.getUserInfo()!=null)return "";
            return u.toString();
        }catch(Exception e){return "";}
    }
    static byte[] read(String url,int limit)throws IOException{
        if(url.isEmpty())throw new IOException("Empty URL");
        HttpURLConnection c=null;
        try{
            for(int i=0;i<5;i++){
                c=(HttpURLConnection)new URL(url).openConnection();
                c.setConnectTimeout(6000); c.setReadTimeout(7000);
                c.setInstanceFollowRedirects(false);
                c.setRequestProperty("User-Agent","NewsOverlay/1.0 Android RSS reader");
                int code=c.getResponseCode();
                if(code>=300 && code<400){
                    String next=https(url,c.getHeaderField("Location"));c.disconnect();c=null;
                    if(next.isEmpty())throw new IOException("Redirect not HTTPS");
                    url=next;continue;
                }
                if(code!=200)throw new IOException("HTTP "+code);
                try(InputStream in=c.getInputStream(); ByteArrayOutputStream out=new ByteArrayOutputStream()){
                    byte[] buf=new byte[8192];int n;
                    while(out.size()<limit && (n=in.read(buf,0,Math.min(buf.length,limit-out.size())))!=-1)out.write(buf,0,n);
                    return out.toByteArray();
                }
            }
            throw new IOException("Too many redirects");
        }finally{if(c!=null)c.disconnect();}
    }
    static String clean(String s){return Html.fromHtml(s,Html.FROM_HTML_MODE_LEGACY).toString().replaceAll("\\s+"," ").trim();}
    static String attr(XmlPullParser p,String name){for(int i=0;i<p.getAttributeCount();i++)if(name.equalsIgnoreCase(p.getAttributeName(i)))return p.getAttributeValue(i);return "";}
    static final Pattern IMG=Pattern.compile("(?is)<img\\b[^>]*?\\bsrc\\s*=\\s*['\"]([^'\"]+)['\"]");
    static final Pattern META=Pattern.compile("(?is)<meta\\b[^>]*>");
    static String imageFromHtml(String s){Matcher m=IMG.matcher(s);return m.find()?m.group(1):"";}
    static long date(String s){
        String[] formats={"EEE, dd MMM yyyy HH:mm:ss Z","EEE, dd MMM yyyy HH:mm:ss z","yyyy-MM-dd'T'HH:mm:ssXXX","yyyy-MM-dd'T'HH:mm:ss.SSSXXX","yyyy-MM-dd HH:mm:ss"};
        for(String f:formats)try{SimpleDateFormat d=new SimpleDateFormat(f,Locale.US);d.setLenient(false);return d.parse(s.trim()).getTime();}catch(Exception ignored){}
        return 0;
    }
    static List<Item> load(Catalog.Source src)throws Exception{
        byte[] data=read(src.feed,3*1024*1024);
        XmlPullParser p=Xml.newPullParser();
        p.setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL,false);
        p.setInput(new ByteArrayInputStream(data),null);
        List<Item> list=new ArrayList<>();
        Item item=null;int root=-1, fieldDepth=-1;String field="";StringBuilder content=new StringBuilder();
        for(int e=p.getEventType();e!=XmlPullParser.END_DOCUMENT;e=p.next()){
            if(e==XmlPullParser.START_TAG){
                String tag=p.getName().toLowerCase(Locale.ROOT);
                if(item==null && (tag.equals("item")||tag.equals("entry"))){
                    item=new Item(src);root=p.getDepth();continue;
                }
                if(item==null)continue;
                if(p.getDepth()==root+1){
                    field=tag;fieldDepth=p.getDepth();content.setLength(0);
                    if(tag.equals("link") && !attr(p,"href").isEmpty() && (attr(p,"rel").isEmpty()||attr(p,"rel").equals("alternate")))item.link=https(src.home,attr(p,"href"));
                }
                if(item.image.isEmpty()){
                    String type=attr(p,"type"),medium=attr(p,"medium");
                    if(tag.equals("thumbnail") || tag.equals("image") || ((tag.equals("content")||tag.equals("enclosure"))&&(type.startsWith("image/")||medium.equals("image")||attr(p,"url").matches("(?i).*\\.(jpg|jpeg|png|webp)(\\?.*)?")))){
                        String u=attr(p,"url");if(u.isEmpty())u=attr(p,"href");item.image=https(src.home,u);
                    }
                    if(tag.equals("img"))item.image=https(src.home,attr(p,"src"));
                }
            }else if(item!=null && (e==XmlPullParser.TEXT||e==XmlPullParser.CDSECT) && fieldDepth>0){
                content.append(p.getText());
            }else if(e==XmlPullParser.END_TAG && item!=null){
                if(p.getDepth()==fieldDepth){
                    String s=content.toString();
                    switch(field){
                        case "title": item.title=clean(s);break;
                        case "link": if(item.link.isEmpty())item.link=https(src.home,s);break;
                        case "pubdate":case "published":case "updated":case "date": if(item.time==0)item.time=date(s);break;
                        case "description":case "summary":case "encoded":case "content":
                            if(item.description.isEmpty())item.description=clean(s);
                            if(item.image.isEmpty())item.image=https(item.link.isEmpty()?src.home:item.link,imageFromHtml(s));break;
                        case "image": if(item.image.isEmpty())item.image=https(src.home,s);break;
                    }
                    fieldDepth=-1;
                }
                if(p.getDepth()==root){
                    if(!item.title.isEmpty())list.add(item);
                    item=null;root=-1;
                    if(list.size()>=30)break;
                }
            }
        }
        return list;
    }
    static String metaValue(String tag,String attr){
        Matcher m=Pattern.compile("(?is)\\b"+attr+"\\s*=\\s*(['\"])(.*?)\\1").matcher(tag);
        return m.find()?m.group(2):"";
    }
    static String siteIcon(Catalog.Source source){
        try {
            String html=new String(read(source.home,256*1024),StandardCharsets.UTF_8);
            Matcher m=Pattern.compile("(?is)<link\\b[^>]*>").matcher(html);
            while(m.find()){
                String tag=m.group(),rel=metaValue(tag,"rel").toLowerCase(Locale.ROOT);
                if(rel.contains("icon")){
                    String url=https(source.home,clean(metaValue(tag,"href")));
                    if(!url.isEmpty()&&!url.toLowerCase(Locale.ROOT).endsWith(".svg"))return url;
                }
            }
        }catch(Exception ignored){}
        return "";
    }
    static String articleImage(Item item){
        if(!item.image.isEmpty())return item.image;
        try{
            String html=new String(read(item.link,512*1024),StandardCharsets.UTF_8);
            Matcher m=META.matcher(html);
            while(m.find()){
                String tag=m.group(),prop=metaValue(tag,"property");
                if(prop.isEmpty())prop=metaValue(tag,"name");
                if(prop.equalsIgnoreCase("og:image")||prop.equalsIgnoreCase("twitter:image")){
                    String url=https(item.link,clean(metaValue(tag,"content")));
                    if(!url.isEmpty())return url;
                }
            }
        }catch(Exception ignored){}
        return "";
    }
    static Bitmap bitmap(String url){
        try{
            byte[] data=read(url,4*1024*1024);
            BitmapFactory.Options opts=new BitmapFactory.Options();opts.inJustDecodeBounds=true;
            BitmapFactory.decodeByteArray(data,0,data.length,opts);
            if(opts.outWidth<=0||opts.outHeight<=0)return null;
            opts.inSampleSize=1;while(Math.max(opts.outWidth,opts.outHeight)/opts.inSampleSize>512)opts.inSampleSize*=2;
            opts.inJustDecodeBounds=false;
            return BitmapFactory.decodeByteArray(data,0,data.length,opts);
        }catch(Exception ignored){return null;}
    }
}
