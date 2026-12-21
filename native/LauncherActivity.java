package com.birdscope.app;

import android.app.*;
import android.content.*;
import android.database.Cursor;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.location.*;
import android.net.Uri;
import android.os.*;
import android.text.*;
import android.util.LruCache;
import android.view.*;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;
import org.json.*;
import java.io.*;
import java.net.*;
import java.util.*;
import java.text.SimpleDateFormat;
import java.util.concurrent.*;

public class LauncherActivity extends Activity implements LocationListener {
    static final int MINT=0xff93f5c5, INK=0xff000000, WHITE=0xfffafbf9, DIM=0xffb0bab7,
        PANEL=0xff101614, LINE=0xff27332e, GOLD=0xffffbe85;
    final String[] tabs={"Guide","Nearby","Saved","Journal"};
    final ArrayList<Bird> guide=new ArrayList<>(), shown=new ArrayList<>();
    final HashMap<String,Bird> byName=new HashMap<>(), byCode=new HashMap<>();
    final LruCache<Integer,Bitmap> art=new LruCache<>(45);
    final ExecutorService worker=Executors.newFixedThreadPool(2);
    SharedPreferences prefs;
    Journal journal;
    LinearLayout root,body;
    ListView list;
    TextView status;
    EditText search;
    int tab, token, radius=25;
    String query="",place="";
    boolean busy,ready;
    String notice="";
    LocationManager gps;
    final Handler main=new Handler(Looper.getMainLooper());
    final Runnable timeout=()->{stopGPS(); toast("No position yet. Enter a city or coordinates.");};

    static class Bird {
        final int id;
        final String name,sci,family,group,order,range,code,taxon,gbif,key;
        String extra="",notes="",site="";
        long row;
        Bird(int i,String... f){
            id=i; name=f[0]; sci=f[1]; family=f[2]; group=f[3]; order=f[4]; range=f[5];
            code=f[6]; taxon=f[7]; gbif=f[8]; key=fold(name+" "+sci+" "+family+" "+group+" "+order);
        }
        Bird copy(){ return new Bird(id,name,sci,family,group,order,range,code,taxon,gbif); }
    }
    static String fold(String s){
        return s.toLowerCase(Locale.ROOT).replace("-","").replace(" ","").replace("'","").replace("’","");
    }
    int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    LinearLayout box(boolean horizontal){
        LinearLayout v=new LinearLayout(this);
        v.setOrientation(horizontal?0:1); v.setGravity(Gravity.CENTER_VERTICAL);
        return v;
    }
    GradientDrawable shape(int bg,int border,int r){
        GradientDrawable g=new GradientDrawable(); g.setColor(bg); g.setCornerRadius(dp(r));
        if(border!=0) g.setStroke(dp(1),border);
        return g;
    }
    void pad(View v,int x,int y){ v.setPadding(dp(x),dp(y),dp(x),dp(y)); }
    void flex(LinearLayout row,View v){row.addView(v,new LinearLayout.LayoutParams(0,-2,1));}
    TextView label(String s,int size,int color){
        TextView v=new TextView(this); v.setTextSize(size); v.setTextColor(color); v.setText(s);
        v.setGravity(Gravity.CENTER_VERTICAL); v.setLineSpacing(0,1.08f);
        return v;
    }
    TextView title(String s){
        TextView v=label(s,30,WHITE); v.setTypeface(Typeface.SERIF,Typeface.BOLD); pad(v,0,6);return v;
    }
    TextView button(String s,boolean active,Runnable r){
        TextView b=label(s,14,active?INK:MINT); b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setMinHeight(dp(50)); b.setGravity(Gravity.CENTER); pad(b,8,8);
        surface(b,active?MINT:PANEL,active?0:LINE,12);
        b.setFocusable(true); b.setOnClickListener(v->r.run()); return b;
    }
    EditText input(String hint,String value){
        EditText e=new EditText(this); e.setSingleLine(); e.setTextSize(16); e.setHint(hint);
        e.setTextColor(WHITE); e.setHintTextColor(DIM); e.setBackground(shape(PANEL,LINE,12));
        e.setMinHeight(dp(52)); pad(e,14,8); e.setText(value); return e;
    }
    final int[] symbols={R.drawable.ic_guide,R.drawable.ic_near,R.drawable.ic_star,R.drawable.ic_book};
    TextView empty;
    LinearLayout emptyPanel;
    LinearLayout nav;
    android.graphics.drawable.Drawable icon(int id,int size,int color){
        android.graphics.drawable.Drawable d=getDrawable(id).mutate();
        d.setTint(color);
        d.setBounds(0,0,dp(size),dp(size));
        return d;
    }
    void surface(View v,int fill,int stroke,int radius){
        v.setBackground(new android.graphics.drawable.RippleDrawable(
            android.content.res.ColorStateList.valueOf(0x33a4cbbb),
            shape(fill,stroke,radius),shape(WHITE,0,radius)));
    }
    void pair(LinearLayout parent,View left,View right){
        android.content.res.Configuration config=getResources().getConfiguration();
        if(config.screenWidthDp<310 || config.fontScale>1.18f){
            parent.addView(left);gap(parent,12);parent.addView(right);
            return;
        }
        LinearLayout row=box(true);
        row.setBaselineAligned(false);
        row.addView(left,new LinearLayout.LayoutParams(0,-1,1));
        row.addView(new Space(this),dp(12),1);
        row.addView(right,new LinearLayout.LayoutParams(0,-1,1));
        parent.addView(row,-1,dp(52));
    }
    TextView action(String text,int id,Runnable run){
        TextView v=button(text,false,run);
        v.setTextSize(13);
        v.setCompoundDrawablePadding(dp(6));
        v.setCompoundDrawables(icon(id,18,MINT),null,null,null);
        v.setPadding(dp(10),dp(9),dp(10),dp(9));
        return v;
    }
    void navigation(){
        View rule=new View(this);rule.setBackgroundColor(LINE);root.addView(rule,-1,dp(1));
        nav=box(true);nav.setBaselineAligned(false);
        for(int i=0;i<4;i++){
            int target=i;
            boolean active=i==tab;
            int tint=active?MINT:DIM;
            TextView item=label(tabs[i],12,tint);
            item.setGravity(Gravity.CENTER);
            item.setTypeface(Typeface.create("sans-serif-medium",0));
            item.setCompoundDrawables(null,icon(symbols[i],22,tint),null,null);
            item.setCompoundDrawablePadding(dp(5));
            item.setSelected(active);
            item.setMinHeight(dp(64));pad(item,1,8);
            item.setFocusable(true);
            surface(item,INK,0,12);
            item.setOnClickListener(v->{if(target!=tab)show(target);else list.smoothScrollToPosition(0);});
            nav.addView(item,new LinearLayout.LayoutParams(0,-1,1));
        }
        root.addView(nav);
    }
    void searchStyle(int symbol){
        search.setCompoundDrawables(icon(symbol,20,DIM),null,null,null);
        search.setCompoundDrawablePadding(dp(10));
        search.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        search.setOnEditorActionListener((v,id,event)->{
            if(id!=android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH)return false;
            hide();
            if(tab==1){stopGPS();lookup(place.trim(),radius);}
            return true;
        });
    }
    void emptyState(){
        boolean blank=shown.isEmpty() && (tab!=1||(!busy&&notice.isEmpty()&&!prefs.contains("rows")));
        emptyPanel.setVisibility(blank?View.VISIBLE:View.GONE);
        status.setVisibility(blank?View.GONE:View.VISIBLE);
        list.setVisibility(blank?View.GONE:View.VISIBLE);
        if(!blank)return;
        String message;
        if(tab==1) message="Find recent sightings\nLast results available offline.";
        else if(tab==3) message="Start your field journal\nOpen a bird and tap Log sighting.";
        else if(tab==2 && search.length()==0) message="No saved birds yet\nTap a star in the guide to save a bird.";
        else message="No matching birds\nTry a different name or family.";
        SpannableString styled=new SpannableString(message);
        int end=message.indexOf('\n');
        styled.setSpan(new android.text.style.ForegroundColorSpan(WHITE),0,end,0);
        styled.setSpan(new android.text.style.RelativeSizeSpan(1.25f),0,end,0);
        empty.setText(styled);
    }
    void gap(LinearLayout v,int h){v.addView(new Space(this),-1,dp(h));}
    void toast(String s){Toast.makeText(this,s,Toast.LENGTH_LONG).show();}
    void hide(){
        ((InputMethodManager)getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(root.getWindowToken(),0);
    }
    String read(InputStream stream)throws IOException{
        StringBuilder s=new StringBuilder();
        try(Reader r=new InputStreamReader(stream,"UTF-8")){
            char[] buf=new char[8192];
            for(int n;(n=r.read(buf))!=-1;){
                if(s.length()>4000000) throw new IOException();
                s.append(buf,0,n);
            }
        }
        return s.toString();
    }
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        prefs=getSharedPreferences("field",0);
        journal=new Journal(openOrCreateDatabase("journal.db",0,null));
        gps=(LocationManager)getSystemService(LOCATION_SERVICE);
        if(Build.VERSION.SDK_INT>=29)getWindow().setNavigationBarContrastEnforced(false);
        root=box(false); root.setBackgroundColor(INK); root.setFitsSystemWindows(true);
        root.setOnApplyWindowInsetsListener((v,i)->{
            int gutter=Math.max(dp(18),(v.getWidth()-dp(660))/2);
            v.setPadding(i.getSystemWindowInsetLeft()+gutter,i.getSystemWindowInsetTop(),
                i.getSystemWindowInsetRight()+gutter,i.getSystemWindowInsetBottom());
            if(nav!=null)nav.setVisibility(i.getSystemWindowInsetBottom()>dp(100)?View.GONE:View.VISIBLE);
            return i.consumeSystemWindowInsets();
        });
        setContentView(root);
        root.addView(title("BirdScope")); root.addView(label("Opening your field guide…",16,MINT));
        if(state!=null){tab=state.getInt("tab");query=state.getString("query","");}
        place=prefs.getString("place","");radius=prefs.getInt("radius",25);
        worker.execute(()->{
            try(BufferedReader r=new BufferedReader(new InputStreamReader(getAssets().open("birds.tsv"),"UTF-8"))){
                for(String line;(line=r.readLine())!=null;){
                    Bird b=new Bird(guide.size(),line.split("\t",-1));
                    guide.add(b); byName.put(b.sci,b);
                    if(!b.code.isEmpty()) byCode.put(b.code,b);
                }
                Collections.sort(guide,(a,b)->a.name.compareToIgnoreCase(b.name));
                runOnUiThread(()->{if(!isDestroyed()){ready=true;show(tab);}});
            } catch(Exception e){runOnUiThread(()->toast("Guide unavailable. Reinstall BirdScope."));}
        });
    }
    @Override public void onSaveInstanceState(Bundle out){
        super.onSaveInstanceState(out);out.putInt("tab",tab);out.putString("query",query);
    }
    @Override public void onBackPressed(){
        if(ready && tab!=0)show(0);
        else if(ready&&!query.isEmpty()){search.setText("");hide();}
        else super.onBackPressed();
    }
    @Override public void onDestroy(){
        stopGPS();worker.shutdownNow(); journal.db.close(); super.onDestroy();
    }
    void show(int page){
        hide();stopGPS();tab=page;root.removeAllViews();
        LinearLayout top=box(true);
        TextView heading=title(new String[]{"Field guide","Birds nearby","Saved birds","Field journal"}[tab]);
        heading.setTextSize(28);
        flex(top,heading);
        ImageButton info=new ImageButton(this);
        info.setImageDrawable(icon(R.drawable.ic_info,22,DIM));
        info.setContentDescription("About BirdScope");surface(info,INK,0,24);
        info.setOnClickListener(v->about());
        top.addView(info,dp(48),dp(48));
        gap(root,8);root.addView(top);gap(root,12);
        body=box(false); body.setGravity(Gravity.TOP);
        root.addView(body,new LinearLayout.LayoutParams(-1,0,1));
        if(tab==0||tab==2){
            search=input("Search birds or families",tab==0?query:"");
            searchStyle(R.drawable.ic_search);
            search.addTextChangedListener(new TextWatcher(){
                public void beforeTextChanged(CharSequence s,int a,int b,int c){}
                public void onTextChanged(CharSequence s,int a,int b,int c){}
                public void afterTextChanged(Editable s){if(tab==0)query=s.toString();refresh();list.setSelection(0);}
            });
            body.addView(search);
        } else if(tab==1) nearbyControls();
        else{
            pair(body,action("Import CSV",R.drawable.ic_receive,()->file(false)),
                action("Export CSV",R.drawable.ic_send,()->file(true)));
        }
        empty=label("",15,DIM);
        empty.setGravity(Gravity.CENTER);
        empty.setLineSpacing(dp(6),1);
        empty.setCompoundDrawables(null,icon(symbols[tab],34,MINT),null,null);
        empty.setCompoundDrawablePadding(dp(18));
        pad(empty,12,0);
        emptyPanel=box(false);
        emptyPanel.setGravity(Gravity.CENTER);
        emptyPanel.addView(empty,-1,-2);
        emptyPanel.setVisibility(View.GONE);
        body.addView(emptyPanel,new LinearLayout.LayoutParams(-1,0,1));
        status=label("",13,DIM);pad(status,0,13);body.addView(status);
        list=new ListView(this);list.setDivider(new android.graphics.drawable.ColorDrawable(LINE));
        list.setDividerHeight(1);list.setAdapter(new Rows());
        list.setOnItemClickListener((p,v,i,id)->details(shown.get(i)));
        body.addView(list,new LinearLayout.LayoutParams(-1,0,1));
        navigation();root.setFocusableInTouchMode(true);root.requestFocus();refresh();
    }
    boolean saved(Bird b){return prefs.getBoolean("star:"+b.sci,false);}
    void toggle(Bird b){
        prefs.edit().putBoolean("star:"+b.sci,!saved(b)).apply();refresh();
    }
    Bird match(String sci,String code,String name,String taxon){
        Bird b=byName.get(sci);if(b==null)b=byCode.get(code);
        return b==null?new Bird(-1,name,sci,"","","","",code,taxon,""):b.copy();
    }
    void refresh(){
        shown.clear();
        if(tab==0||tab==2){
            String q=fold(search.getText().toString());
            for(Bird b:guide)if((tab==0||saved(b))&&b.key.contains(q))shown.add(b);
            status.setText(shown.isEmpty()?(tab==2?"Tap ☆ in the guide to save birds.":"Try another name or family."):
                String.format(Locale.US,"%,d species  ·  Offline  ·  AI illustrations",shown.size()));
        } else if(tab==3){
            HashSet<String> unique=new HashSet<>();
            try(Cursor c=journal.rows()){
                while(c.moveToNext()){
                    Bird b=match(c.getString(1),"",c.getString(0),c.getString(2));
                    String stamp=c.getString(3);
                    try{
                        SimpleDateFormat iso=new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",Locale.US);
                        iso.setTimeZone(TimeZone.getTimeZone("UTC"));
                        stamp=new SimpleDateFormat("dd MMM yyyy",Locale.ENGLISH).format(iso.parse(stamp));
                    }catch(Exception ignored){}
                    b.extra=stamp+(c.getString(4).isEmpty()?"":"  ·  "+c.getString(4));
                    b.notes=c.getString(6);b.site=c.getString(4);b.row=c.getLong(7);
                    shown.add(b);unique.add(b.sci);
                }
            }
            status.setText(shown.isEmpty()?"Open a bird and tap Log sighting to start.":shown.size()+(shown.size()==1?" sighting":" sightings")+"  ·  "+unique.size()+" species  ·  On this device");
        } else reports();
        emptyState();
        ((Rows)list.getAdapter()).notifyDataSetChanged();
    }
    void image(ImageView v,Bird b){
        Bitmap bmp=art.get(b.id);
        if(bmp==null&&b.id>=0){
            try(InputStream i=getAssets().open("art/"+b.id+".webp")){
                bmp=BitmapFactory.decodeStream(i);if(bmp!=null)art.put(b.id,bmp);
            } catch(IOException ignored){}
        }
        if(bmp==null)v.setImageResource(R.drawable.mark);else v.setImageBitmap(bmp);
    }
    class Rows extends BaseAdapter {
        public int getCount(){return shown.size();}
        public Object getItem(int i){return shown.get(i);}
        public long getItemId(int i){return i;}
        public View getView(int pos,View old,ViewGroup parent){
            Bird b=shown.get(pos);
            LinearLayout row=(LinearLayout)old;
            if(row==null){
                row=box(true);pad(row,0,12);
                ImageView pic=new ImageView(LauncherActivity.this);pic.setBackground(shape(PANEL,0,14));
                row.addView(pic,dp(64),dp(64));
                LinearLayout labels=box(false);pad(labels,12,0);flex(row,labels);
                TextView common=label("",16,WHITE);
                common.setTypeface(Typeface.create("sans-serif-medium",0));labels.addView(common);
                TextView latin=label("",13,DIM);latin.setTypeface(Typeface.DEFAULT,Typeface.ITALIC);
                latin.setPadding(0,dp(3),0,0);labels.addView(latin);labels.addView(label("",13,GOLD));
                ImageView star=new ImageView(LauncherActivity.this);star.setScaleType(ImageView.ScaleType.CENTER);surface(star,INK,0,24);
                row.addView(star,dp(48),dp(54));
            }
            image((ImageView)row.getChildAt(0),b);
            LinearLayout l=(LinearLayout)row.getChildAt(1);
            ((TextView)l.getChildAt(0)).setText(b.name);
            ((TextView)l.getChildAt(1)).setText(b.sci);
            ((TextView)l.getChildAt(2)).setText(b.extra);l.getChildAt(2).setVisibility(b.extra.isEmpty()?8:0);
            ImageView star=(ImageView)row.getChildAt(2);star.setVisibility(b.id<0?8:0);
            star.setImageDrawable(icon(saved(b)?R.drawable.ic_filled:R.drawable.ic_star,22,saved(b)?MINT:DIM));
            star.setContentDescription((saved(b)?"Unsave ":"Save ")+b.name);
            star.setOnClickListener(v->toggle(b));return row;
        }
    }
    AlertDialog sheet(LinearLayout content){
        ScrollView sc=new ScrollView(this);pad(content,20,16);sc.addView(content);
        AlertDialog a=new AlertDialog.Builder(this).setView(sc).setNegativeButton("Close",null).create();
        a.show();a.getWindow().setBackgroundDrawable(shape(INK,LINE,20));return a;
    }
    void link(LinearLayout content,String title,String url){
        gap(content,12);content.addView(button(title+"  ↗",false,()->{
            try{startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(url)));}
            catch(ActivityNotFoundException e){toast("No browser installed.");}
        }));
    }
    void details(Bird b){
        hide();
        LinearLayout card=box(false);ImageView pic=new ImageView(this);image(pic,b);
        card.addView(pic,-1,dp(156));card.addView(label(b.id>=0?"AI illustration  ·  Verify field marks":"Unmatched report",12,DIM));
        TextView birdTitle=title(b.name);birdTitle.setTextSize(26);card.addView(birdTitle);card.addView(label(b.sci,17,MINT));gap(card,10);
        if(!b.extra.isEmpty())card.addView(label(b.extra,15,GOLD));
        if(!b.notes.isEmpty())card.addView(label(b.notes,16,WHITE));
        gap(card,14);
        AlertDialog a=sheet(card);
        card.addView(button("Log sighting",true,()->{a.dismiss();record(b);}));
        gap(card,12);
        if(b.id>=0)card.addView(button(saved(b)?"Remove from saved":"Save bird",false,()->{toggle(b);a.dismiss();}));
        if(b.row>0)gap(card,12);
        if(b.row>0)card.addView(button("Delete sighting",false,()->new AlertDialog.Builder(this)
            .setMessage("Delete this journal entry?").setNegativeButton("Cancel",null)
            .setPositiveButton("Delete",(d,i)->{journal.db.delete("entries","rowid=?",new String[]{""+b.row});a.dismiss();refresh();}).show()));
        gap(card,14);
        if(!b.family.isEmpty())card.addView(label(b.group+"  ·  "+b.family+"\n"+b.order,14,DIM));
        if(!b.range.isEmpty()){
            gap(card,14);card.addView(label("RANGE   /   AVILIST",12,MINT));gap(card,5);
            card.addView(label(b.range,16,WHITE));
        }
        gap(card,18);card.addView(label("ONLINE RESOURCES",12,DIM));
        if(b.code.matches("[A-Za-z0-9]+")){
            link(card,"eBird species account","https://ebird.org/species/"+b.code);
            link(card,"Macaulay Library photos","https://ebird.org/media/catalog?taxonCode="+b.code+"&mediaType=photo");
        }
        link(card,"Xeno-canto recordings","https://xeno-canto.org/explore?query="+Uri.encode(b.sci));
        if(b.gbif.matches("[0-9]+"))link(card,"GBIF distribution","https://www.gbif.org/species/"+b.gbif);
        link(card,"iNaturalist observations","https://www.inaturalist.org/observations?taxon_name="+Uri.encode(b.sci));
    }
    void record(Bird b){
        LinearLayout form=box(false);pad(form,20,12);
        Calendar when=Calendar.getInstance();
        SimpleDateFormat day=new SimpleDateFormat("dd MMM yyyy",Locale.ENGLISH);
        TextView date=button(day.format(when.getTime()),false,()->{});
        date.setOnClickListener(v->{
            DatePickerDialog picker=new DatePickerDialog(this,(p,y,m,d)->{
                when.set(y,m,d);date.setText(day.format(when.getTime()));
            },when.get(Calendar.YEAR),when.get(Calendar.MONTH),when.get(Calendar.DAY_OF_MONTH));
            picker.getDatePicker().setMaxDate(System.currentTimeMillis());picker.show();
        });
        EditText site=input("Place (optional)",b.site),notes=input("Field notes", "");
        notes.setSingleLine(false);notes.setMinLines(2);
        form.addView(date);gap(form,12);form.addView(site);gap(form,12);form.addView(notes);
        new AlertDialog.Builder(this).setTitle(b.name).setView(form).setNegativeButton("Cancel",null)
            .setPositiveButton("Save sighting",(d,i)->{
                SimpleDateFormat utc=new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",Locale.US);
                utc.setTimeZone(TimeZone.getTimeZone("UTC"));
                journal.add(b.name,b.sci,b.taxon,utc.format(when.getTime()),site.getText().toString(),"",notes.getText().toString());
                toast("Sighting saved on this phone");show(3);
            }).show();
    }
    void file(boolean export){
        Intent i=new Intent(export?Intent.ACTION_CREATE_DOCUMENT:Intent.ACTION_OPEN_DOCUMENT);
        i.setType(export?"text/csv":"*/*");i.addCategory(Intent.CATEGORY_OPENABLE);
        if(export)i.putExtra(Intent.EXTRA_TITLE,"BirdScope-journal.csv");
        try{startActivityForResult(i,export?10:11);}catch(ActivityNotFoundException e){toast("File picker unavailable");}
    }
    @Override public void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(result!=RESULT_OK||data==null||data.getData()==null)return;
        try{
            if(request==10)journal.write(getContentResolver().openOutputStream(data.getData(),"wt"));
            else journal.read(getContentResolver().openInputStream(data.getData()));
            if(ready)refresh();toast(request==10?"Journal exported":"Imported. Duplicate entries skipped.");
        } catch(Exception e){toast("File error. Choose a BirdScope checklist CSV or another destination.");}
    }
    void about(){
        LinearLayout panel=box(false);panel.addView(title("BirdScope"));
        panel.addView(label("2.0.1   /   ANDROID",13,MINT));gap(panel,12);
        panel.addView(label("Guide, saved birds and journal work offline. Export your journal before uninstalling. Uninstalling clears local data.\n\nNearby sends city names to Open-Meteo (GeoNames) and rounded coordinates to BirdScope’s eBird service on request. The last result stays on this phone. Resource links open your browser.\n",15,WHITE));
        try{panel.addView(label(read(getAssets().open("credits.txt")),14,DIM));}catch(IOException ignored){}
        link(panel,"Bird illustrations and data","https://github.com/alchaincyf/huashu-bird-sticker");
        link(panel,"AviList","https://doi.org/10.2173/avilist.v2026");
        link(panel,"eBird","https://ebird.org/");
        link(panel,"Open-Meteo","https://open-meteo.com/");
        sheet(panel);
    }
    void nearbyControls(){
        search=input("City or latitude, longitude",place);searchStyle(R.drawable.ic_near);body.addView(search);
        search.addTextChangedListener(new TextWatcher(){
            public void beforeTextChanged(CharSequence s,int a,int b,int c){}
            public void onTextChanged(CharSequence s,int a,int b,int c){}
            public void afterTextChanged(Editable s){place=s.toString();}
        });
        gap(body,12);
        TextView dist=button(radius+" km",false,()->{});
        dist.setCompoundDrawables(null,null,icon(R.drawable.ic_down,18,MINT),null);
        pad(dist,12,8);
        dist.setOnClickListener(v->new AlertDialog.Builder(this).setTitle("Search radius")
            .setItems(new String[]{"5 km","10 km","25 km","50 km"},(d,i)->{
                radius=new int[]{5,10,25,50}[i];dist.setText(radius+" km");
            }).show());
        pair(body,dist,action("Locate",R.drawable.ic_locate,this::locate));
        gap(body,12);
        body.addView(button("Search",true,()->{hide();stopGPS();lookup(place.trim(),radius);}));
        gap(body,12);
        TextView hint=label("eBird · Last 14 days\nSearch sends rounded coordinates.",12,DIM);
        hint.setGravity(Gravity.CENTER);hint.setLineSpacing(dp(3),1);body.addView(hint);
    }
    void reports(){
        String summary="Search online to keep a list for offline use.";
        try{
            JSONArray a=new JSONArray(prefs.getString("rows","[]"));
            for(int i=0;i<a.length();i++){
                JSONObject o=a.getJSONObject(i);Bird b=match(o.optString("sciName"),o.optString("speciesCode"),o.optString("comName"),"");
                b.site=o.optString("locName");b.extra=o.optString("obsDt")+"\n"+b.site;shown.add(b);
            }
            if(prefs.contains("rows"))summary=prefs.getString("area","")+"  ·  "+a.length()+" species\nSaved "+java.text.DateFormat.getDateTimeInstance(2,3).format(new Date(prefs.getLong("time",0)));
        }catch(Exception e){summary="Search again to update the list.";}
        status.setText((busy?"Contacting eBird…\n":notice)+summary);
    }
    String get(String url)throws Exception{
        HttpURLConnection c=(HttpURLConnection)new URL(url).openConnection();
        c.setConnectTimeout(15000);c.setReadTimeout(90000);
        if(url.startsWith("https://birdscope-ebird.onrender.com/"))c.setRequestProperty("Origin","https://sayandeepgit.github.io");
        try{return read(c.getInputStream());}finally{c.disconnect();}
    }
    void lookup(String term,int km){
        if(term.isEmpty()){toast("Enter a place or coordinates.");return;}
        int task=++token;busy=true;notice="";refresh();
        worker.execute(()->{
            try{
                double lat,lng;String area=term;
                if(term.matches("[-+0-9.,\\s]+")){
                    String[] pair=term.split("\\s*,\\s*|\\s+");
                    if(pair.length!=2)throw new NumberFormatException();
                    lat=Double.parseDouble(pair[0]);lng=Double.parseDouble(pair[1]);
                    if(Math.abs(lat)>90||Math.abs(lng)>180)throw new NumberFormatException();
                }else{
                    JSONObject geo=new JSONObject(get("https://geocoding-api.open-meteo.com/v1/search?count=1&language=en&name="+Uri.encode(term)));
                    JSONArray cities=geo.optJSONArray("results");
                    if(cities==null||cities.length()==0)throw new NumberFormatException();
                    JSONObject city=cities.getJSONObject(0);lat=city.getDouble("latitude");lng=city.getDouble("longitude");
                    area=city.getString("name")+", "+city.optString("country");
                }
                String endpoint=String.format(Locale.US,"https://birdscope-ebird.onrender.com/recent?lat=%.2f&lng=%.2f&radius=%d",lat,lng,km);
                JSONArray a=new JSONArray(get(endpoint));
                for(int i=0;i<a.length();i++)a.getJSONObject(i).getString("speciesCode");
                String caption=area+"  ·  "+km+" km";
                runOnUiThread(()->{
                    if(task!=token||isDestroyed())return;
                    prefs.edit().putString("rows",a.toString()).putString("area",caption).putString("place",term)
                        .putInt("radius",km).putLong("time",System.currentTimeMillis()).apply();
                    busy=false;if(tab==1){refresh();list.setSelection(0);}
                });
            }catch(Exception e){
                runOnUiThread(()->{
                    if(task!=token||isDestroyed())return;
                    busy=false;notice=e instanceof NumberFormatException?"Try another city or enter latitude, longitude.\n":"Couldn’t refresh. Check connection or retry later.\n";
                    if(tab==1)refresh();
                });
            }
        });
    }
    void locate(){
        if(checkSelfPermission(android.Manifest.permission.ACCESS_COARSE_LOCATION)!=0){
            requestPermissions(new String[]{android.Manifest.permission.ACCESS_COARSE_LOCATION,android.Manifest.permission.ACCESS_FINE_LOCATION},5);return;
        }
        stopGPS();
        try{
            boolean waiting=false;
            for(String p:new String[]{"network","gps"}){
                if(p.equals("gps")&&checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION)!=0)continue;
                if(gps.isProviderEnabled(p)){gps.requestLocationUpdates(p,0,0,this);waiting=true;}
            }
            if(waiting){main.postDelayed(timeout,25000);toast("Finding your position…");}
            else toast("Enable location or enter a city.");
        }catch(Exception e){stopGPS();toast("Location unavailable. Enter a city.");}
    }
    void stopGPS(){main.removeCallbacks(timeout);if(gps!=null)try{gps.removeUpdates(this);}catch(SecurityException ignored){}}
    @Override protected void onPause(){stopGPS();super.onPause();}
    @Override public void onRequestPermissionsResult(int code,String[] p,int[] results){
        super.onRequestPermissionsResult(code,p,results);
        if(code==5&&tab==1&&ready){
            if(checkSelfPermission(android.Manifest.permission.ACCESS_COARSE_LOCATION)==0)locate();
            else toast("Enter a city or coordinates instead.");
        }
    }
    public void onLocationChanged(Location l){
        stopGPS();if(tab==1)search.setText(String.format(Locale.US,"%.2f, %.2f",l.getLatitude(),l.getLongitude()));
    }
    public void onProviderEnabled(String p){}
    public void onProviderDisabled(String p){}
    public void onStatusChanged(String p,int s,Bundle extras){}
}