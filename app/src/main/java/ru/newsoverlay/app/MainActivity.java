package ru.newsoverlay.app;

import android.Manifest;
import android.app.*;
import android.os.*;
import android.content.*;
import android.content.pm.PackageManager;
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
    private String tab="Источники";
    private boolean pendingStart=false;
    private int dp(float v){return Math.round(v*getResources().getDisplayMetrics().density);}
    private GradientDrawable bg(int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;}
    @Override public void onCreate(Bundle b){super.onCreate(b);draw();}
    @Override protected void onResume(){super.onResume();if(status!=null)updateStatus();}
    private TextView text(String s,int size,int color){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);return t;}
    private LinearLayout vertical(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);return l;}
    private void heading(LinearLayout l,String s){TextView t=text(s,17,BLUE);t.setTypeface(null,Typeface.BOLD);t.setPadding(0,dp(16),0,dp(7));l.addView(t);}
    private void draw(){
        root=vertical();root.setBackgroundColor(BG);root.setPadding(dp(18),dp(10),dp(18),dp(10));setContentView(root);
        TextView title=text("Новости поверх экрана",25,FG);title.setTypeface(null,Typeface.BOLD);root.addView(title);
        status=text("",13,MUTED);status.setPadding(0,dp(5),0,dp(12));root.addView(status);
        LinearLayout tabs=new LinearLayout(this);
        for(String name:new String[]{"Источники","Отображение"}){
            Button b=new Button(this);b.setText(name);b.setAllCaps(false);b.setTextColor(FG);b.setBackground(bg(name.equals(tab)?0xff31536b:PANEL,10));
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(48),1);lp.setMargins(dp(2),0,dp(2),0);tabs.addView(b,lp);
            b.setOnClickListener(v->{tab=name;draw();});
        }
        root.addView(tabs);
        ScrollView scroll=new ScrollView(this);body=vertical();body.setPadding(0,dp(6),0,dp(10));scroll.addView(body);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        if(tab.equals("Источники"))sources();else display();
        Button start=new Button(this);start.setText("Запустить / применить");start.setAllCaps(false);start.setTextColor(0xff102130);start.setBackground(bg(BLUE,12));root.addView(start,new LinearLayout.LayoutParams(-1,dp(52)));start.setOnClickListener(v->start());
        Button stop=new Button(this);stop.setText("Остановить показ");stop.setAllCaps(false);stop.setOnClickListener(v->{stopService(new Intent(this,OverlayService.class));status.postDelayed(this::updateStatus,250);});root.addView(stop);
        updateStatus();
    }
    private void updateStatus(){status.setText(OverlayService.running?"Показ включён • настройки применяются автоматически":Settings.canDrawOverlays(this)?"Показ выключен • разрешение получено":"Показ выключен • требуется разрешение поверх приложений");}
    private void sources(){
        Set<String> selected=Prefs.selected(this);count=text("Выбрано: "+selected.size()+" из "+Catalog.SOURCES.size(),14,MUTED);body.addView(count);
        String previous="";
        for(Catalog.Source s:Catalog.SOURCES){
            if(!previous.equals(s.category)){heading(body,s.category);previous=s.category;}
            CheckBox box=new CheckBox(this);box.setText(s.name);box.setTextColor(FG);box.setTextSize(16);box.setChecked(selected.contains(s.id));box.setPadding(dp(8),0,0,0);body.addView(box,new LinearLayout.LayoutParams(-1,dp(44)));
            box.setOnCheckedChangeListener((b,on)->{Set<String> ids=Prefs.selected(this);if(on)ids.add(s.id);else ids.remove(s.id);Prefs.get(this).edit().putStringSet("sources",ids).apply();count.setText("Выбрано: "+ids.size()+" из "+Catalog.SOURCES.size());});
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
        slider("Интервал между новостями","seconds",4,120,10," сек.");
        TextView motion=text("Старая новость уходит вверх, новая появляется снизу. Через 2 секунды новая новость дважды плавно мигает.",13,MUTED);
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
    private void start(){
        if(Prefs.selected(this).isEmpty()){Toast.makeText(this,"Выберите хотя бы один источник",Toast.LENGTH_SHORT).show();return;}
        if(!Settings.canDrawOverlays(this)){
            startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,Uri.parse("package:"+getPackageName())));
            Toast.makeText(this,"Разрешите показ поверх приложений, затем нажмите «Запустить» снова",Toast.LENGTH_LONG).show();return;
        }
        if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED&&!pendingStart){
            pendingStart=true;requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},12);return;
        }
        launch();
    }
    @Override public void onRequestPermissionsResult(int code,String[] p,int[] r){super.onRequestPermissionsResult(code,p,r);if(code==12)launch();}
    private void launch(){if(!Settings.canDrawOverlays(this))return;Intent i=new Intent(this,OverlayService.class);startForegroundService(i);status.postDelayed(this::updateStatus,400);}
}
