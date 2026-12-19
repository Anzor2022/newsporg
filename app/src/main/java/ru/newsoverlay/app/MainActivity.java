package ru.newsoverlay.app;

import android.app.*;
import android.os.*;
import android.content.*;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import java.util.*;

public class MainActivity extends Activity {
    private final int BG=0xff101821, PANEL=0xff1a2734, FG=0xffecf4fc, MUTED=0xff9cb2c5, BLUE=0xff80c9ff;
    private LinearLayout root, body;
    private TextView status, count;
    private Button permissionRetry;
    private final Handler main=new Handler(Looper.getMainLooper());
    private String tab="Источники";
    private boolean settingsOpen=false, permissionPrompted=false, launchPending=false, launchError=false;
    private int dp(float v){return Math.round(v*getResources().getDisplayMetrics().density);}
    private GradientDrawable bg(int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;}
    @Override public void onCreate(Bundle b){
        super.onCreate(b);
        if(b!=null){settingsOpen=b.getBoolean("settingsOpen");tab=b.getString("settingsTab","Источники");permissionPrompted=b.getBoolean("permissionPrompted");}
        draw();
    }
    @Override protected void onSaveInstanceState(Bundle out){
        super.onSaveInstanceState(out);out.putBoolean("settingsOpen",settingsOpen);out.putString("settingsTab",tab);out.putBoolean("permissionPrompted",permissionPrompted);
    }
    @Override public void onBackPressed(){
        if(settingsOpen){settingsOpen=false;draw();autoStart();}else super.onBackPressed();
    }
    @Override protected void onResume(){
        super.onResume();updateStatus();autoStart();
    }
    @Override protected void onDestroy(){
        main.removeCallbacksAndMessages(null);super.onDestroy();
    }
    private TextView text(String s,int size,int color){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);return t;}
    private LinearLayout vertical(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);return l;}
    private void heading(LinearLayout l,String s){TextView t=text(s,17,BLUE);t.setTypeface(null,Typeface.BOLD);t.setPadding(0,dp(16),0,dp(7));l.addView(t);}
    private void draw(){
        permissionRetry=null;root=vertical();root.setBackgroundColor(BG);root.setPadding(dp(18),dp(10),dp(18),dp(10));setContentView(root);
        LinearLayout header=new LinearLayout(this);header.setGravity(Gravity.CENTER_VERTICAL);
        TextView title=text(settingsOpen?"Настройки":getString(R.string.app_name),25,FG);
        title.setTypeface(null,Typeface.BOLD);
        if(settingsOpen){
            ImageButton back=new ImageButton(this);
            back.setImageResource(R.drawable.ic_back);back.setContentDescription("Назад");
            back.setBackground(bg(PANEL,12));back.setPadding(dp(12),dp(12),dp(12),dp(12));
            LinearLayout.LayoutParams bp=new LinearLayout.LayoutParams(dp(46),dp(46));bp.setMargins(0,0,dp(12),0);
            header.addView(back,bp);back.setOnClickListener(v->{settingsOpen=false;draw();autoStart();});
        }
        header.addView(title,new LinearLayout.LayoutParams(0,-2,1));
        if(!settingsOpen){
            ImageButton settings=new ImageButton(this);
            settings.setImageResource(R.drawable.ic_settings);settings.setContentDescription("Настройки");
            settings.setPadding(dp(11),dp(11),dp(11),dp(11));settings.setBackground(bg(PANEL,12));
            header.addView(settings,new LinearLayout.LayoutParams(dp(46),dp(46)));
            settings.setOnClickListener(v->{settingsOpen=true;draw();});
        }
        root.addView(header);
        status=text("",13,MUTED);status.setPadding(0,dp(5),0,dp(12));
        if(settingsOpen){
            TextView hint=text("Изменения сохраняются автоматически",13,MUTED);
            hint.setPadding(0,dp(6),0,dp(12));root.addView(hint);
            LinearLayout tabs=new LinearLayout(this);
            for(String name:new String[]{"Источники","Отображение"}){
                Button b=new Button(this);b.setText(name);b.setAllCaps(false);b.setTextColor(FG);b.setBackground(bg(name.equals(tab)?0xff31536b:PANEL,10));
                LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(48),1);lp.setMargins(dp(2),0,dp(2),0);tabs.addView(b,lp);
                b.setOnClickListener(v->{tab=name;draw();});
            }
            root.addView(tabs);
            ScrollView scroll=new ScrollView(this);body=vertical();body.setPadding(0,dp(6),0,dp(10));scroll.addView(body);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
            if(tab.equals("Источники"))sources();else display();
            return;
        }
        TextView subtitle=text("Новости поверх других приложений",14,MUTED);subtitle.setPadding(0,dp(6),0,dp(22));root.addView(subtitle);
        ScrollView scroll=new ScrollView(this);body=vertical();scroll.addView(body);
        root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout summary=vertical();summary.setBackground(bg(PANEL,16));
        summary.setPadding(dp(16),dp(16),dp(16),dp(16));body.addView(summary,new LinearLayout.LayoutParams(-1,-2));
        TextView h=text("Показ новостей",20,FG);h.setTypeface(null,Typeface.BOLD);summary.addView(h);
        summary.addView(status);
        summary.addView(summaryValue("Источники",Prefs.selected(this).size()+" из "+Catalog.SOURCES.size()));
        summary.addView(summaryValue("Новостей на экране","до "+Prefs.num(this,"visible",3)));
        summary.addView(summaryValue("Смена блока","каждые "+Math.max(4,Prefs.num(this,"seconds",10))+" сек."));
        permissionRetry=new Button(this);permissionRetry.setText("Разрешить показ поверх приложений");
        permissionRetry.setAllCaps(false);permissionRetry.setTextColor(0xff102130);permissionRetry.setBackground(bg(BLUE,12));
        root.addView(permissionRetry,new LinearLayout.LayoutParams(-1,dp(52)));
        permissionRetry.setOnClickListener(v->requestOverlayPermission());
        updateStatus();
    }
    private LinearLayout summaryValue(String label,String value){
        LinearLayout line=new LinearLayout(this);line.setGravity(Gravity.CENTER_VERTICAL);
        line.setPadding(0,dp(10),0,dp(10));
        line.addView(text(label,14,MUTED),new LinearLayout.LayoutParams(0,-2,1));
        TextView v=text(value,15,FG);v.setTypeface(null,Typeface.BOLD);line.addView(v);
        return line;
    }
    private void updateStatus(){
        boolean allowed=Settings.canDrawOverlays(this);
        if(permissionRetry!=null)permissionRetry.setVisibility(allowed?View.GONE:View.VISIBLE);
        if(status==null)return;
        if(!allowed)status.setText("Для автозапуска разрешите показ поверх приложений");
        else if(Prefs.selected(this).isEmpty())status.setText("Выберите хотя бы один источник в настройках");
        else if(OverlayService.running)status.setText("Показ включён автоматически");
        else if(launchError)status.setText("Не удалось запустить показ. Откройте приложение повторно.");
        else status.setText("Автоматический запуск…");
    }
    private void sources(){
        Set<String> selected=Prefs.selected(this);count=text("Выбрано: "+selected.size()+" из "+Catalog.SOURCES.size(),14,MUTED);body.addView(count);
        String previous="";
        for(Catalog.Source s:Catalog.SOURCES){
            if(!previous.equals(s.category)){heading(body,s.category);previous=s.category;}
            CheckBox box=new CheckBox(this);box.setText(s.name);box.setTextColor(FG);box.setTextSize(16);box.setChecked(selected.contains(s.id));box.setPadding(dp(8),0,0,0);body.addView(box,new LinearLayout.LayoutParams(-1,dp(44)));
            box.setOnCheckedChangeListener((b,on)->{Set<String> ids=Prefs.selected(this);if(on)ids.add(s.id);else ids.remove(s.id);Prefs.get(this).edit().putStringSet("sources",ids).apply();count.setText("Выбрано: "+ids.size()+" из "+Catalog.SOURCES.size());if(on)autoStart();});
        }
    }
    private void slider(String label,String key,int min,int max,int def,String unit){
        TextView t=text("",16,FG);body.addView(t);SeekBar bar=new SeekBar(this);bar.setMax(max-min);int val=Math.max(min,Math.min(max,Prefs.num(this,key,def)));bar.setProgress(val-min);t.setText(label+": "+val+unit);body.addView(bar);
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onProgressChanged(SeekBar s,int progress,boolean user){t.setText(label+": "+(progress+min)+unit);if(user)Prefs.put(MainActivity.this,key,progress+min);}
            public void onStartTrackingTouch(SeekBar b){} public void onStopTrackingTouch(SeekBar b){}
        });
    }
    private void options(String label,String key,String[] labels,int def){
        heading(body,label);RadioGroup group=new RadioGroup(this);
        for(int i=0;i<labels.length;i++){RadioButton b=new RadioButton(this);b.setText(labels[i]);b.setTextColor(FG);b.setId(View.generateViewId());group.addView(b);final int index=i;if(i==Prefs.num(this,key,def))b.setChecked(true);b.setOnClickListener(v->Prefs.put(this,key,index));}
        body.addView(group);
    }
    private void toggle(String label,String k,boolean def){Switch sw=new Switch(this);sw.setText(label);sw.setTextColor(FG);sw.setChecked(Prefs.bool(this,k,def));sw.setPadding(0,dp(10),0,dp(10));body.addView(sw);sw.setOnCheckedChangeListener((b,v)->Prefs.put(this,k,v));}
    private void backgroundColorPicker(){
        int[] colors={0xff000000,0xffffffff,0xff152c43,0xff8b182a,0xff146137,0xffdca32c};
        String[] names={"Чёрный","Белый","Тёмно-синий","Красный","Зелёный","Жёлтый"};
        heading(body,"Цвет фона");
        LinearLayout row=new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView current=text("",14,FG);
        View swatch=new View(this);
        Runnable update=()->{
            int c=Prefs.num(this,"bgColor",Color.BLACK);
            swatch.setBackground(bg(c,6));
            current.setText(String.format(Locale.ROOT,"#%06X",c&0xffffff));
        };
        for(int i=0;i<colors.length;i++){
            final int choice=colors[i];
            Button b=new Button(this);
            b.setContentDescription(names[i]);
            b.setBackground(bg(choice,8));
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(36),1);
            lp.setMargins(dp(3),0,dp(3),0);
            row.addView(b,lp);
            b.setOnClickListener(v->{Prefs.put(this,"bgColor",choice);update.run();});
        }
        body.addView(row);
        LinearLayout info=new LinearLayout(this);info.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams sp=new LinearLayout.LayoutParams(dp(32),dp(32));sp.setMargins(0,0,dp(8),0);
        info.addView(swatch,sp);info.addView(current,new LinearLayout.LayoutParams(0,-2,1));
        Button custom=new Button(this);custom.setAllCaps(false);custom.setText("Свой цвет");
        info.addView(custom);body.addView(info);
        custom.setOnClickListener(v->{
            EditText input=new EditText(this);
            input.setSingleLine(true);input.setHint("#112233");
            input.setText(String.format(Locale.ROOT,"#%06X",Prefs.num(this,"bgColor",Color.BLACK)&0xffffff));
            AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Цвет фона (HEX)").setView(input)
                .setNegativeButton("Отмена",null).setPositiveButton("Применить",null).create();
            dialog.setOnShowListener(d->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(b->{
                String hex=input.getText().toString().trim();
                if(!hex.startsWith("#"))hex="#"+hex;
                if(!hex.matches("#[0-9a-fA-F]{6}")){input.setError("Введите 6 символов HEX");return;}
                Prefs.put(this,"bgColor",Color.parseColor(hex));update.run();dialog.dismiss();
            }));
            dialog.show();
        });
        update.run();
    }
    private void display(){
        heading(body,"Прокрутка");
        slider("Интервал смены блока","seconds",4,120,10," сек.");
        TextView motion=text("Все старые строки уходят вверх, и снизу появляется новый блок. Через 2 секунды все новые строки дважды плавно мигают вместе.",13,MUTED);
        body.addView(motion);
        slider("Количество строк новостей","visible",1,5,3,"");
        slider("Обновление лент","refresh",5,60,10," мин.");
        heading(body,"Текст");
        slider("Размер шрифта","font",10,40,18," sp");
        toggle("Жирный шрифт","bold",false);
        toggle("Курсив","italic",false);
        options("Цвет текста","color",new String[]{"Белый","Чёрный","Жёлтый","Зелёный","Голубой","Розовый"},0);
        toggle("Название источника","showSource",true);toggle("Время публикации","showTime",true);
        toggle("Контрастная тень текста","shadow",true);
        heading(body,"Фон");
        toggle("Показывать фон","bgEnabled",false);
        slider("Непрозрачность фона","bgOpacity",0,100,55,"%");
        backgroundColorPicker();
        options("Ориентация","orientation",new String[]{"Автоматически (по экрану)","Вертикальная","Горизонтальная"},0);
        options("Положение","position",new String[]{"Сверху","По центру","Снизу"},0);
        slider("Отступ от края экрана","offset",0,200,30," dp");
        options("Изображения","imageMode",new String[]{"Фото новости, иначе иконка сайта","Только иконка сайта","Только текст"},0);
        slider("Размер изображения","imageSize",24,112,64," dp");
        TextView note=text("При выключенном фоне или непрозрачности 0% фон полностью прозрачный. Ориентация меняет только ленту. Android может скрывать её на защищённых экранах.",14,MUTED);note.setPadding(0,dp(12),0,dp(12));body.addView(note);
    }
    private void requestOverlayPermission(){
        permissionPrompted=true;
        try{
            startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,Uri.parse("package:"+getPackageName())));
        }catch(ActivityNotFoundException e){
            Toast.makeText(this,"Разрешите показ поверх приложений в настройках Android",Toast.LENGTH_LONG).show();
        }
    }
    private void autoStart(){
        if(isFinishing()||isDestroyed()||Prefs.selected(this).isEmpty())return;
        if(!Settings.canDrawOverlays(this)){
            if(!permissionPrompted)requestOverlayPermission();
            updateStatus();return;
        }
        // Android 13+ notification permission is not required for foreground-service startup.
        // Do not block automatic startup with an optional notification-permission dialog.
        if(OverlayService.running||launchPending){updateStatus();return;}
        launchPending=true;launchError=false;
        try{
            startForegroundService(new Intent(this,OverlayService.class));
            updateStatus();
            main.postDelayed(()->{
                launchPending=false;launchError=!OverlayService.running;updateStatus();
            },1500);
        }catch(RuntimeException e){
            launchPending=false;launchError=true;updateStatus();
        }
    }
}
