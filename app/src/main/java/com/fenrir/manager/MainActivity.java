package com.fenrir.manager;

import android.app.Activity;
import android.os.Bundle;
import android.content.Intent;
import android.net.Uri;
import android.graphics.Color;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import java.util.ArrayList;

public class MainActivity extends Activity {
    final int bg = Color.rgb(12,15,19), panel = Color.rgb(25,30,36), silver = Color.rgb(198,207,216), muted = Color.rgb(139,151,163);
    LinearLayout root, list;
    ArrayList<Uri> imports = new ArrayList<>();
    TextView status;
    int dp(float v){ return (int)(v*getResources().getDisplayMetrics().density); }
    TextView text(String s,int size,int color){ TextView t=new TextView(this); t.setText(s); t.setTextSize(size); t.setTextColor(color); return t; }
    void heading(String s){ TextView t=text(s,18,silver); t.setTypeface(null,Typeface.BOLD); t.setPadding(0,dp(18),0,dp(8)); root.addView(t); }
    void card(String name,String desc,String action,Runnable click){
        LinearLayout c=new LinearLayout(this); c.setOrientation(1); c.setPadding(dp(16),dp(14),dp(16),dp(14)); c.setBackgroundColor(panel);
        TextView n=text("ᚠ  "+name,17,silver); n.setTypeface(null,Typeface.BOLD); c.addView(n);
        TextView d=text(desc,13,muted); d.setPadding(0,dp(5),0,dp(10)); c.addView(d);
        Button b=new Button(this); b.setText(action); b.setTextColor(bg); b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(silver)); b.setOnClickListener(v->click.run()); c.addView(b);
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2); p.bottomMargin=dp(10); root.addView(c,p);
    }
    @Override public void onCreate(Bundle b){ super.onCreate(b); getWindow().setStatusBarColor(bg); getWindow().setNavigationBarColor(bg); build(); }
    void build(){
        root=new LinearLayout(this); root.setOrientation(1); root.setPadding(dp(18),dp(24),dp(18),dp(16)); root.setBackgroundColor(bg);
        ScrollView scroll=new ScrollView(this); scroll.setFillViewport(true); scroll.addView(root); setContentView(scroll);
        TextView logo=text("ᚠ  FENRIR",30,silver); logo.setTypeface(Typeface.create("sans-serif-condensed",Typeface.BOLD)); root.addView(logo);
        TextView sub=text("THE PRIVATE REALM  •  APP VAULT",10,muted); sub.setPadding(0,0,0,dp(16)); root.addView(sub);
        TextView intro=text("Your apps. Your rules.",20,Color.WHITE); root.addView(intro);
        TextView desc=text("A private app library forged in the North.",13,muted); desc.setPadding(0,dp(4),0,dp(12)); root.addView(desc);
        heading("FENRIR BUILDS");
        card("FENRIR FB","Social • First project in the forge","COMING SOON",()->Toast.makeText(this,"FENRIR FB build will appear here.",Toast.LENGTH_SHORT).show());
        card("YOUR APK VAULT","Import an APK from your phone into your private library.","IMPORT APK",()->pickApk());
        heading("IMPORTED APPS");
        list=new LinearLayout(this); list.setOrientation(1); root.addView(list);
        status=text("No APKs imported yet.",13,muted); list.addView(status);
        heading("REALM STATUS");
        TextView foot=text("Version 0.1.0  •  Local library prototype\nOnline catalogue and automatic updates will be connected next.",12,muted); root.addView(foot);
    }
    void pickApk(){ Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT); i.setType("application/vnd.android.package-archive"); i.addCategory(Intent.CATEGORY_OPENABLE); startActivityForResult(i,41); }
    @Override protected void onActivityResult(int r,int c,Intent d){ super.onActivityResult(r,c,d); if(r==41 && c==RESULT_OK && d!=null){ Uri u=d.getData(); if(u!=null){ try{ getContentResolver().takePersistableUriPermission(u,Intent.FLAG_GRANT_READ_URI_PERMISSION); }catch(Exception ignored){} imports.add(u); refresh(); } } }
    void refresh(){ list.removeAllViews(); for(Uri u:imports){ LinearLayout row=new LinearLayout(this); row.setOrientation(1); row.setPadding(dp(12),dp(10),dp(12),dp(10)); row.setBackgroundColor(panel);
        TextView name=text("APK PACKAGE",15,silver); row.addView(name); TextView path=text(u.getLastPathSegment()==null?"Imported APK":u.getLastPathSegment(),12,muted); row.addView(path);
        Button install=new Button(this); install.setText("INSTALL"); install.setOnClickListener(v->{ try{ Intent in=new Intent(Intent.ACTION_VIEW); in.setDataAndType(u,"application/vnd.android.package-archive"); in.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION); startActivity(in); }catch(Exception e){ Toast.makeText(this,"Unable to open installer: "+e.getMessage(),Toast.LENGTH_LONG).show(); }}); row.addView(install); list.addView(row); }
    }
}
