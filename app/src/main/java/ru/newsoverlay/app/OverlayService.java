package ru.newsoverlay.app;
import android.app.*;
import android.animation.ValueAnimator;
import android.content.res.Configuration;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.hardware.input.InputManager;
import android.os.*;
import android.provider.Settings;
import android.util.LruCache;
import android.view.*;
import android.view.animation.AccelerateDecelerateInterpolator;
import android.widget.*;
import java.util.*;
import java.util.concurrent.*;
import java.text.SimpleDateFormat;

public class OverlayService extends Service implements SharedPreferences.OnSharedPreferenceChangeListener {
    static volatile boolean running=false;
    static final String STOP="ru.newsoverlay.app.STOP";
    final Handler main=new Handler(Looper.getMainLooper());
    final ExecutorService refreshWorker=Executors.newSingleThreadExecutor();
    final ExecutorService feeds=Executors.newFixedThreadPool(5);
    final ExecutorService pictures=Executors.newFixedThreadPool(3);
    final Map<String,List<Feeds.Item>> cachedFeeds=new HashMap<>();
    final LruCache<String,Bitmap> images=new LruCache<String,Bitmap>(12*1024*1024){
        @Override protected int sizeOf(String k,Bitmap b){return b.getByteCount();}
    };
    WindowManager wm; LinearLayout stack;
    FrameLayout window, viewport;
    int logicalWidth, availableHeight, rowHeight, rotation;
    int visibleRows;
    List<Feeds.Item> items=new ArrayList<>();
    final Set<String> seen=new LinkedHashSet<>();
    int cursor=0;boolean fetching=false,dead=false;
    final Runnable tick=this::advance, refresh=this::refreshNews, rebuildTask=this::rebuild;
    private int dp(float v){return Math.round(v*getResources().getDisplayMetrics().density);}
    @Override public IBinder onBind(Intent i){return null;}
    @Override public void onCreate(){
        super.onCreate();wm=(WindowManager)getSystemService(WINDOW_SERVICE);
        Prefs.get(this).registerOnSharedPreferenceChangeListener(this);
    }
    private Notification notification(String status){
        NotificationManager nm=getSystemService(NotificationManager.class);
        NotificationChannel ch=new NotificationChannel("news_overlay",getString(R.string.app_name),NotificationManager.IMPORTANCE_LOW);
        ch.setDescription("Управление включённой новостной лентой");nm.createNotificationChannel(ch);
        PendingIntent open=PendingIntent.getActivity(this,1,new Intent(this,MainActivity.class),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        PendingIntent stop=PendingIntent.getService(this,2,new Intent(this,OverlayService.class).setAction(STOP),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        return new Notification.Builder(this,"news_overlay").setSmallIcon(R.drawable.ic_news).setContentTitle(getString(R.string.app_name)).setContentText(status).setContentIntent(open).setOngoing(true).addAction(new Notification.Action.Builder(null,"Остановить",stop).build()).build();
    }
    private void updateNotification(String status){getSystemService(NotificationManager.class).notify(13,notification(status));}
    @Override public int onStartCommand(Intent intent,int flags,int id){
        if(intent!=null&&STOP.equals(intent.getAction())){stopSelf();return START_NOT_STICKY;}
        if(!Settings.canDrawOverlays(this)){stopSelf();return START_NOT_STICKY;}
        try{
            if(Build.VERSION.SDK_INT>=34) startForeground(13,notification("Загрузка лент…"),ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
            else startForeground(13,notification("Загрузка лент…"));
        }catch(Exception e){stopSelf();return START_NOT_STICKY;}
        running=true;rebuild();refreshNews();return START_NOT_STICKY;
    }
    @Override public void onSharedPreferenceChanged(SharedPreferences p,String key){
        if(dead||!running)return;
        main.removeCallbacks(rebuildTask);main.postDelayed(rebuildTask,250);
        if("sources".equals(key)){main.post(()->{filterSelected();refreshNews();});}
        if("refresh".equals(key)){main.removeCallbacks(refresh);main.postDelayed(refresh,Prefs.num(this,"refresh",10)*60000L);}
    }
    private void filterSelected(){
        Set<String> selected=Prefs.selected(this);
        items.removeIf(i->!selected.contains(i.source.id));cursor=0;rebuild();
    }
    private int textColor(){int[] colors={Color.WHITE,Color.BLACK,0xffffe05c,0xff68db8b,0xff69bcff,0xffff8b8b};return colors[Math.max(0,Math.min(colors.length-1,Prefs.num(this,"color",0)))];}
    private int fontSize(){return Math.max(10,Math.min(40,Prefs.num(this,"font",18)));}
    private int fontStyle(){
        return (Prefs.bool(this,"bold",false)?Typeface.BOLD:Typeface.NORMAL)
            | (Prefs.bool(this,"italic",false)?Typeface.ITALIC:Typeface.NORMAL);
    }
    private int backgroundColor(){
        if(!Prefs.bool(this,"bgEnabled",false))return Color.TRANSPARENT;
        int opacity=Math.max(0,Math.min(100,Prefs.num(this,"bgOpacity",55)));
        return (Math.round(opacity*255f/100f)<<24)|(Prefs.num(this,"bgColor",Color.BLACK)&0x00ffffff);
    }
    private void calculateGeometry(){
        Point screen=new Point();
        wm.getDefaultDisplay().getSize(screen);
        boolean physicalLandscape=screen.x>screen.y;
        int orientation=Prefs.num(this,"orientation",0);
        rotation=(orientation==1 && physicalLandscape)?-90:(orientation==2 && !physicalLandscape)?90:0;
        logicalWidth=rotation==0?screen.x:screen.y;
        int logicalScreenHeight=rotation==0?screen.y:screen.x;
        int offset=Prefs.num(this,"position",0)==1?0:dp(Prefs.num(this,"offset",30));
        availableHeight=Math.max(dp(48),logicalScreenHeight-offset-dp(16));
        int titleHeight=label("",fontSize()).getLineHeight()*3;
        int metaHeight=(Prefs.bool(this,"showSource",true)||Prefs.bool(this,"showTime",true))
            ?label("",Math.max(11,fontSize()-5)).getLineHeight():0;
        int imageHeight=Prefs.num(this,"imageMode",0)==2?0:dp(Prefs.num(this,"imageSize",64));
        rowHeight=Math.min(availableHeight,Math.max(imageHeight,titleHeight+metaHeight)+dp(12));
        visibleRows=Math.max(1,Math.min(Math.max(1,items.size()),
            Math.min(Prefs.num(this,"visible",3),availableHeight/Math.max(1,rowHeight))));
    }
    private WindowManager.LayoutParams windowParams(int logicalHeight){
        int width=rotation==0?logicalWidth:logicalHeight;
        int height=rotation==0?logicalHeight:logicalWidth;
        WindowManager.LayoutParams p=new WindowManager.LayoutParams(width,height,WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE|WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,PixelFormat.TRANSLUCENT);
        int pos=Prefs.num(this,"position",0);
        int offset=pos==1?0:dp(Prefs.num(this,"offset",30));
        if(rotation==0){
            p.gravity=Gravity.CENTER_HORIZONTAL|(pos==2?Gravity.BOTTOM:pos==1?Gravity.CENTER_VERTICAL:Gravity.TOP);
            p.y=offset;
        }else{
            int side=pos==1?Gravity.CENTER_HORIZONTAL:
                ((pos==0)==(rotation==90)?Gravity.RIGHT:Gravity.LEFT);
            p.gravity=Gravity.CENTER_VERTICAL|side;
            p.x=offset;
        }
        if(Build.VERSION.SDK_INT>=31){
            InputManager im=(InputManager)getSystemService(INPUT_SERVICE);
            p.alpha=Math.min(0.79f,im.getMaximumObscuringOpacityForTouch());
        }
        return p;
    }
    private void removeWindow(){
        if(stack!=null){stack.animate().cancel();}
        if(window!=null){try{wm.removeViewImmediate(window);}catch(Exception ignored){}}
        window=null;viewport=null;stack=null;
    }
    private void rebuild(){
        if(dead||!running)return;
        main.removeCallbacks(tick);
        if(!Settings.canDrawOverlays(this)){stopSelf();return;}
        List<Feeds.Item> preserve=new ArrayList<>();
        if(stack!=null){
            Set<String> selected=Prefs.selected(this);
            for(int i=0;i<stack.getChildCount();i++){
                Object tag=stack.getChildAt(i).getTag();
                if(tag instanceof Feeds.Item && selected.contains(((Feeds.Item)tag).source.id))
                    preserve.add((Feeds.Item)tag);
            }
        }
        removeWindow();calculateGeometry();
        window=new FrameLayout(this);
        window.setClipChildren(true);
        viewport=new FrameLayout(this);
        viewport.setClipChildren(true);
        viewport.setBackgroundColor(backgroundColor());
        int logicalHeight=rowHeight*visibleRows;
        FrameLayout.LayoutParams vp=new FrameLayout.LayoutParams(logicalWidth,logicalHeight,Gravity.CENTER);
        viewport.setRotation(rotation);window.addView(viewport,vp);
        stack=new LinearLayout(this);stack.setOrientation(LinearLayout.VERTICAL);
        stack.setPadding(dp(12),0,dp(12),0);
        stack.setBackgroundColor(Color.TRANSPARENT);stack.setClipChildren(true);
        viewport.addView(stack,new FrameLayout.LayoutParams(logicalWidth,logicalHeight,Gravity.TOP));
        try{wm.addView(window,windowParams(logicalHeight));}catch(Exception e){stopSelf();return;}
        if(items.isEmpty()){message(Prefs.selected(this).isEmpty()?"Выберите источники в настройках":fetching?"Загрузка новостей…":"Ожидание новостей…");}
        else {
            List<View> newRows=new ArrayList<>();
            for(int i=0;i<visibleRows;i++){
                View view=row(i<preserve.size()?preserve.get(i):next());
                stack.addView(view,new LinearLayout.LayoutParams(-1,rowHeight));
                if(i>=preserve.size())newRows.add(view);
            }
            blinkNew(newRows,stack);
            scheduleTick();
        }
    }
    private void message(String s){
        if(stack==null)return;
        stack.animate().cancel();stack.setTranslationY(0);stack.removeAllViews();
        TextView t=label(s,fontSize());t.setGravity(Gravity.CENTER_VERTICAL);
        stack.addView(t,new LinearLayout.LayoutParams(-1,rowHeight));
        if(viewport!=null && window!=null){
            viewport.getLayoutParams().height=rowHeight;viewport.requestLayout();
            stack.getLayoutParams().height=rowHeight;stack.requestLayout();
            try{wm.updateViewLayout(window,windowParams(rowHeight));}catch(Exception ignored){}
        }
    }
    private TextView label(String s,int size){
        TextView t=new TextView(this);t.setText(s);t.setTextSize(size);int color=textColor();t.setTextColor(color);
        t.setTypeface(Typeface.DEFAULT,fontStyle());
        if(Prefs.bool(this,"shadow",true))t.setShadowLayer(dp(2),dp(1),dp(1),color==Color.BLACK?Color.WHITE:Color.BLACK);
        return t;
    }
    @Override public void onConfigurationChanged(Configuration config){
        super.onConfigurationChanged(config);
        if(running&&!dead)rebuild();
    }
    private Feeds.Item next(){
        for(int i=0;i<items.size();i++){
            Feeds.Item item=items.get(Math.floorMod(cursor++,items.size()));
            if(seen.add(item.key())){
                if(seen.size()>1000){Iterator<String> it=seen.iterator();it.next();it.remove();}
                return item;
            }
        }
        seen.clear();Feeds.Item item=items.get(Math.floorMod(cursor++,items.size()));seen.add(item.key());return item;
    }
    private View row(Feeds.Item item){
        LinearLayout row=new LinearLayout(this);row.setTag(item);row.setGravity(Gravity.CENTER_VERTICAL);row.setPadding(0,dp(5),0,dp(5));row.setOrientation(LinearLayout.HORIZONTAL);
        int mode=Prefs.num(this,"imageMode",0);
        if(mode!=2){
            int size=dp(Prefs.num(this,"imageSize",64));
            FrameLayout frame=new FrameLayout(this);GradientDrawable shape=new GradientDrawable();shape.setColor(0x55245680);shape.setCornerRadius(dp(5));frame.setBackground(shape);frame.setClipToOutline(true);
            TextView initial=label(item.source.name.substring(0,Math.min(2,item.source.name.length())).toUpperCase(Locale.ROOT),18);initial.setGravity(Gravity.CENTER);frame.addView(initial,new FrameLayout.LayoutParams(-1,-1));
            ImageView image=new ImageView(this);image.setScaleType(mode==0?ImageView.ScaleType.CENTER_CROP:ImageView.ScaleType.FIT_CENTER);frame.addView(image,new FrameLayout.LayoutParams(-1,-1));
            LinearLayout.LayoutParams ip=new LinearLayout.LayoutParams(size,size);ip.setMargins(0,0,dp(9),0);row.addView(frame,ip);
            loadImage(item,image,initial,mode);
        }
        LinearLayout words=new LinearLayout(this);words.setOrientation(LinearLayout.VERTICAL);
        String meta="";
        if(Prefs.bool(this,"showSource",true))meta=item.source.name;
        if(Prefs.bool(this,"showTime",true)&&item.time>0){if(!meta.isEmpty())meta+="  •  ";meta+=new SimpleDateFormat("HH:mm",Locale.getDefault()).format(new Date(item.time));}
        if(!meta.isEmpty()){TextView text=label(meta,Math.max(11,fontSize()-5));words.addView(text);}
        TextView title=label(item.title,fontSize());title.setMaxLines(3);title.setEllipsize(android.text.TextUtils.TruncateAt.END);words.addView(title);
        row.addView(words,new LinearLayout.LayoutParams(0,-2,1));return row;
    }
    private void loadImage(Feeds.Item item,ImageView view,TextView initial,int mode){
        String cacheKey=mode==0?item.source.id+"|"+item.key():item.source.id+"|icon";
        Bitmap old=images.get(cacheKey);
        if(old!=null){view.setImageBitmap(old);initial.setVisibility(View.GONE);return;}
        try{pictures.execute(()->{
            Bitmap result=null;
            if(mode==0){String url=Feeds.articleImage(item);if(!url.isEmpty())result=Feeds.bitmap(url);}
            if(result==null){
                String iconKey=item.source.id+"|icon";
                result=images.get(iconKey);
                if(result==null){result=Feeds.bitmap(Feeds.https(item.source.home,"/favicon.ico"));if(result==null)result=Feeds.bitmap(Feeds.siteIcon(item.source));if(result!=null)images.put(iconKey,result);}
            }
            if(result!=null){images.put(cacheKey,result);Bitmap bitmap=result;main.post(()->{if(!dead){view.setImageBitmap(bitmap);initial.setVisibility(View.GONE);}});}
        });}catch(RejectedExecutionException ignored){}
    }
    private void scheduleTick(){
        main.removeCallbacks(tick);
        main.postDelayed(tick,Math.max(4,Prefs.num(this,"seconds",10))*1000L);
    }
    private void blinkNew(List<View> views,LinearLayout owner){
        if(views.isEmpty())return;
        main.postDelayed(()->{
            if(dead||owner!=stack)return;
            ValueAnimator blink=ValueAnimator.ofFloat(1f,0.22f);
            blink.setDuration(350);
            blink.setRepeatCount(3);
            blink.setRepeatMode(ValueAnimator.REVERSE);
            blink.setInterpolator(new AccelerateDecelerateInterpolator());
            blink.addUpdateListener(a->{
                if(dead||owner!=stack){a.cancel();return;}
                float alpha=(float)a.getAnimatedValue();
                for(View view:views)if(view.getParent()==owner)view.setAlpha(alpha);
            });
            blink.start();
        },2000);
    }
    private List<Feeds.Item> nextBatch(int count,LinearLayout owner){
        Set<String> current=new HashSet<>();
        for(int i=0;i<owner.getChildCount();i++){
            Object tag=owner.getChildAt(i).getTag();
            if(tag instanceof Feeds.Item)current.add(((Feeds.Item)tag).key());
        }
        List<Feeds.Item> fresh=new ArrayList<>(), replay=new ArrayList<>();
        Set<String> eligible=new HashSet<>();
        if(items.isEmpty())return fresh;
        int n=items.size(), start=Math.floorMod(cursor,n);
        for(int i=0;i<n;i++){
            Feeds.Item item=items.get((start+i)%n);
            if(current.contains(item.key())||!eligible.add(item.key()))continue;
            if(seen.contains(item.key()))replay.add(item);else fresh.add(item);
        }
        // Never mix an outgoing headline into the incoming block.
        if(fresh.size()+replay.size()<count)return Collections.emptyList();
        List<Feeds.Item> batch=new ArrayList<>(count);
        fresh.addAll(replay);
        for(int i=0;i<count;i++){
            Feeds.Item item=fresh.get(i);
            batch.add(item);seen.add(item.key());
            cursor=(items.indexOf(item)+1)%n;
        }
        while(seen.size()>1000){Iterator<String> it=seen.iterator();it.next();it.remove();}
        return batch;
    }
    private void advance(){
        if(dead||stack==null||items.isEmpty())return;
        if(stack.getChildCount()==0){rebuild();return;}
        LinearLayout target=stack;
        int count=target.getChildCount(), height=rowHeight, blockHeight=count*height;
        if(target.getHeight()<=0){scheduleTick();return;}
        List<Feeds.Item> batch=nextBatch(count,target);
        // Wait for enough distinct headlines rather than showing the old block again.
        if(batch.size()!=count){scheduleTick();return;}
        List<View> incoming=new ArrayList<>(count);
        for(Feeds.Item item:batch){
            View view=row(item);incoming.add(view);
            target.addView(view,new LinearLayout.LayoutParams(-1,height));
        }
        target.getLayoutParams().height=2*blockHeight;
        target.requestLayout();
        target.postOnAnimation(()->{
            if(dead||target!=stack||items.isEmpty()||incoming.get(0).getParent()!=target)return;
            target.animate().translationY(-blockHeight).setDuration(550)
                .setInterpolator(new AccelerateDecelerateInterpolator()).withEndAction(()->{
                    if(dead||target!=stack||items.isEmpty()||incoming.get(0).getParent()!=target)return;
                    target.removeViews(0,count);
                    target.setTranslationY(0);
                    target.getLayoutParams().height=blockHeight;
                    target.requestLayout();
                    blinkNew(incoming,target);
                    scheduleTick();
                }).start();
        });
    }
    private void refreshNews(){
        if(dead||!running||fetching)return;
        Set<String> ids=Prefs.selected(this);if(ids.isEmpty()){message("Выберите источники в настройках");return;}
        fetching=true;main.removeCallbacks(refresh);
        if(items.isEmpty())message("Загрузка новостей…");
        refreshWorker.execute(()->{
            Map<String,Future<List<Feeds.Item>>> jobs=new LinkedHashMap<>();
            for(Catalog.Source s:Catalog.SOURCES)if(ids.contains(s.id))jobs.put(s.id,feeds.submit(()->Feeds.load(s)));
            Map<String,List<Feeds.Item>> success=new HashMap<>();
            for(Map.Entry<String,Future<List<Feeds.Item>>> e:jobs.entrySet()){
                try{List<Feeds.Item> list=e.getValue().get(35,TimeUnit.SECONDS);if(!list.isEmpty())success.put(e.getKey(),list);}
                catch(Exception ex){e.getValue().cancel(true);}
            }
            main.post(()->{
                if(dead)return;fetching=false;cachedFeeds.putAll(success);
                Set<String> current=Prefs.selected(this);
                List<Feeds.Item> merged=new ArrayList<>();Set<String> unique=new HashSet<>();
                for(Catalog.Source s:Catalog.SOURCES)if(current.contains(s.id))for(Feeds.Item item:cachedFeeds.getOrDefault(s.id,Collections.emptyList()))if(unique.add(item.key()))merged.add(item);
                merged.sort((a,b)->Long.compare(b.time,a.time));
                if(merged.size()>400)merged=new ArrayList<>(merged.subList(0,400));
                boolean wasEmpty=items.isEmpty();items=merged;cursor=0;
                if(items.isEmpty()){main.removeCallbacks(tick);if(stack!=null){stack.animate().cancel();stack.setTranslationY(0);}message(current.isEmpty()?"Выберите источники в настройках":"Не удалось загрузить новости");}
                else if(wasEmpty||stack==null)rebuild();
                int count=0;for(String s:current)if(success.containsKey(s))count++;
                updateNotification("Источники: "+count+"/"+current.size()+" • новостей: "+items.size());
                main.removeCallbacks(refresh);
                if(!current.equals(ids))main.post(refresh);else main.postDelayed(refresh,Prefs.num(this,"refresh",10)*60000L);
            });
        });
    }
    @Override public void onDestroy(){
        dead=true;running=false;Prefs.get(this).unregisterOnSharedPreferenceChangeListener(this);main.removeCallbacksAndMessages(null);
        removeWindow();
        refreshWorker.shutdownNow();feeds.shutdownNow();pictures.shutdownNow();stopForeground(STOP_FOREGROUND_REMOVE);super.onDestroy();
    }
}
