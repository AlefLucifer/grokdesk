package ai.arena.neonracer;

import android.app.Activity;
import android.os.Bundle;
import android.content.Intent;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Privacy-first device care dashboard. Android intentionally retains control of protected operations. */
public class MainActivity extends Activity {
    private int ink=Color.rgb(238,243,255), muted=Color.rgb(151,166,193), cyan=Color.rgb(87,236,220);
    private LinearLayout root;
    @Override public void onCreate(Bundle state) { super.onCreate(state); getWindow().setStatusBarColor(Color.rgb(8,14,29)); getWindow().setNavigationBarColor(Color.rgb(8,14,29)); build(); }
    private GradientDrawable bg(int color,int stroke) { GradientDrawable d=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{color,Color.rgb(18,29,52)}); d.setCornerRadius(dp(22)); d.setStroke(dp(1),stroke); return d; }
    private int dp(float x){return (int)(x*getResources().getDisplayMetrics().density+.5f);}
    private TextView text(String s,int size,int color,boolean bold){TextView t=new TextView(this);t.setText(s);t.setTextColor(color);t.setTextSize(size);if(bold)t.setTypeface(Typeface.DEFAULT,Typeface.BOLD);return t;}
    private void build(){
        ScrollView scroll=new ScrollView(this); scroll.setFillViewport(true); scroll.setBackgroundColor(Color.rgb(7,12,25)); root=new LinearLayout(this);root.setOrientation(1);root.setPadding(dp(22),dp(18),dp(22),dp(28));scroll.addView(root);setContentView(scroll);
        TextView brand=text("✦  AEGIS     DEVICE CARE",14,cyan,true);brand.setLetterSpacing(.11f);root.addView(brand);
        TextView title=text("Your phone,\nin a safer state.",34,ink,true); LinearLayout.LayoutParams tp=new LinearLayout.LayoutParams(-1,-2);tp.topMargin=dp(25);root.addView(title,tp);
        TextView sub=text("Private-by-design tools for everyday device health.",14,muted,false);LinearLayout.LayoutParams sp=new LinearLayout.LayoutParams(-1,-2);sp.topMargin=dp(10);root.addView(sub,sp);
        LinearLayout hero=new LinearLayout(this);hero.setOrientation(1);hero.setPadding(dp(20),dp(19),dp(20),dp(20));hero.setBackground(bg(Color.rgb(20,41,58),Color.rgb(42,108,111)));LinearLayout.LayoutParams hp=new LinearLayout.LayoutParams(-1,-2);hp.topMargin=dp(25);root.addView(hero,hp);
        hero.addView(text("●  LIVE CONNECTION",12,cyan,true));hero.addView(text(connection(),23,ink,true),margin(0,9,0,0));hero.addView(text("No traffic is routed through Aegis. Diagnostics stay on this device.",13,muted,false),margin(0,8,0,0));
        section("DEVICE TOOLS");
        card("⌁","Storage & cache","Review storage and clear temporary files safely.","OPEN STORAGE SETTINGS",v->open(new Intent("android.settings.INTERNAL_STORAGE_SETTINGS")));
        card("◈","Security checkup","Review installed apps and Android security controls.","OPEN SECURITY SETTINGS",v->open(new Intent("android.settings.SECURITY_SETTINGS")));
        card("⌁","Network diagnostics","Check whether Wi-Fi or mobile data is currently connected.","REFRESH STATUS",v->{build();});
        section("CALL & MESSAGE SAFETY");
        LinearLayout note=new LinearLayout(this);note.setOrientation(1);note.setPadding(dp(18),dp(18),dp(18),dp(18));note.setBackground(bg(Color.rgb(25,28,45),Color.rgb(72,77,115)));root.addView(note,margin(0,12,0,0));note.addView(text("Important limitation",15,ink,true));note.addView(text("Android does not let ordinary apps silently scan or remove other apps, clear their private caches, inspect call contents, or block network eavesdropping. Aegis never claims to do those things. Use end-to-end encrypted calling and Android’s built-in spam / security controls.",13,muted,false),margin(0,8,0,0));
        TextView foot=text("No broad permissions • No background monitoring • You stay in control",12,muted,false);foot.setGravity(Gravity.CENTER);root.addView(foot,margin(0,24,0,0));
    }
    private LinearLayout.LayoutParams margin(int l,int t,int r,int b){LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.setMargins(dp(l),dp(t),dp(r),dp(b));return p;}
    private void section(String s){TextView t=text(s,12,muted,true);t.setLetterSpacing(.12f);root.addView(t,margin(2,25,0,0));}
    private void card(String icon,String name,String desc,String action,View.OnClickListener click){LinearLayout c=new LinearLayout(this);c.setOrientation(1);c.setPadding(dp(17),dp(17),dp(17),dp(16));c.setBackground(bg(Color.rgb(17,25,44),Color.rgb(37,52,79)));root.addView(c,margin(0,11,0,0));LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER_VERTICAL);c.addView(row);TextView i=text(icon,24,cyan,true);row.addView(i);TextView n=text("  "+name,18,ink,true);row.addView(n);c.addView(text(desc,13,muted,false),margin(0,9,0,0));Button b=new Button(this);b.setText(action);b.setTextColor(cyan);b.setTextSize(12);b.setAllCaps(false);b.setBackground(bg(Color.rgb(20,48,61),Color.rgb(38,106,111)));c.addView(b,margin(0,12,0,0));b.setOnClickListener(click);}
    private String connection(){try{ConnectivityManager cm=(ConnectivityManager)getSystemService(CONNECTIVITY_SERVICE);NetworkCapabilities n=cm.getNetworkCapabilities(cm.getActiveNetwork());if(n==null)return "Not connected";if(n.hasTransport(NetworkCapabilities.TRANSPORT_WIFI))return "Wi-Fi connected";if(n.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR))return "Mobile data connected";if(n.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET))return "Ethernet connected";return "Connected";}catch(Exception e){return "Status unavailable";}}
    private void open(Intent i){try{startActivity(i);}catch(Exception e){startActivity(new Intent(android.provider.Settings.ACTION_SETTINGS));}}
}
