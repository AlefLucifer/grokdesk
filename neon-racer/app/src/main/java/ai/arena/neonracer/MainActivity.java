package ai.arena.neonracer;

import android.app.Activity;
import android.app.ActivityManager;
import android.os.Bundle;
import android.os.Build;
import android.content.Intent;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.animation.AlphaAnimation;
import android.view.animation.Animation;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.net.URL;
import javax.net.ssl.HttpsURLConnection;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Aegis: transparent device-care tools that respect Android's security boundaries. */
public class MainActivity extends Activity {
    private final int ink=Color.rgb(239,244,255), muted=Color.rgb(159,174,199), cyan=Color.rgb(104,239,221);
    private LinearLayout root; private TextView connectionValue, memoryValue, diagnosticValue; private Button diagnosticButton;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private int dp(float x){return (int)(x*getResources().getDisplayMetrics().density+.5f);}
    private GradientDrawable panel(int a,int b,int stroke){GradientDrawable d=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{a,b});d.setCornerRadius(dp(23));d.setStroke(dp(1),stroke);return d;}
    private TextView label(String s,int size,int color,boolean bold){TextView t=new TextView(this);t.setText(s);t.setTextColor(color);t.setTextSize(size);if(bold)t.setTypeface(Typeface.DEFAULT,Typeface.BOLD);t.setTextDirection(View.TEXT_DIRECTION_RTL);return t;}
    private LinearLayout.LayoutParams lp(int top){LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.topMargin=dp(top);return p;}
    @Override public void onCreate(Bundle b){super.onCreate(b);getWindow().setStatusBarColor(Color.rgb(8,13,27));getWindow().setNavigationBarColor(Color.rgb(8,13,27));render();}
    private void render(){
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);scroll.setBackgroundColor(Color.rgb(8,13,27));root=new LinearLayout(this);root.setOrientation(1);root.setPadding(dp(22),dp(20),dp(22),dp(32));scroll.addView(root);setContentView(scroll);
        TextView brand=label("✦  اَیجیس  |  مراقبت هوشمند دستگاه",14,cyan,true);brand.setGravity(Gravity.RIGHT);brand.setLetterSpacing(.02f);root.addView(brand);
        TextView title=label("آرامشِ دیجیتال،\nاز همین‌جا شروع می‌شود.",30,ink,true);root.addView(title,lp(23));
        root.addView(label("ابزارهای شفاف برای بررسی سلامت گوشی و اتصال شما.",14,muted,false),lp(9));
        LinearLayout hero=box(Color.rgb(18,48,59),Color.rgb(20,30,52),Color.rgb(55,126,130));hero.setPadding(dp(20),dp(19),dp(20),dp(20));root.addView(hero,lp(22));
        TextView badge=label("●  وضعیت زندهٔ دستگاه",12,cyan,true);hero.addView(badge);AlphaAnimation pulse=new AlphaAnimation(.72f,1f);pulse.setDuration(1500);pulse.setRepeatMode(Animation.REVERSE);pulse.setRepeatCount(Animation.INFINITE);badge.startAnimation(pulse);
        connectionValue=label(connectionName(),24,ink,true);hero.addView(connectionValue,lp(9));hero.addView(label("بررسی لحظه‌ای شبکه؛ بدون شنود یا ارسال دادهٔ شخصی.",13,muted,false),lp(6));
        LinearLayout stats=new LinearLayout(this);stats.setOrientation(LinearLayout.HORIZONTAL);hero.addView(stats,lp(17));
        LinearLayout stat1=new LinearLayout(this);stat1.setOrientation(1);stat1.setPadding(dp(12),dp(11),dp(8),dp(11));stat1.setBackground(panel(Color.rgb(24,59,66),Color.rgb(22,46,59),Color.rgb(49,93,99)));stats.addView(stat1,new LinearLayout.LayoutParams(0,-2,1));stat1.addView(label("حافظهٔ آزاد",11,muted,false));memoryValue=label(memorySummary(),16,ink,true);stat1.addView(memoryValue,lp(5));
        LinearLayout stat2=new LinearLayout(this);stat2.setOrientation(1);stat2.setPadding(dp(12),dp(11),dp(8),dp(11));stat2.setBackground(panel(Color.rgb(27,38,64),Color.rgb(21,31,52),Color.rgb(53,66,99)));LinearLayout.LayoutParams s2=new LinearLayout.LayoutParams(0,-2,1);s2.setMargins(dp(9),0,0,0);stats.addView(stat2,s2);stat2.addView(label("حریم خصوصی",11,muted,false));stat2.addView(label("محلی و امن",16,ink,true),lp(5));
        section("ابزارهای دستگاه");
        card("◉","مدیریت فضای ذخیره‌سازی","باز کردن ابزار رسمی اندروید برای بررسی فضا و پاک‌سازی امن.","رفتن به تنظیمات ذخیره‌سازی",v->openStorage());
        card("⌁","آزمون اتصال اینترنت","بررسی DNS و دسترسی HTTPS؛ حجم مصرفی بسیار کم است.","شروع آزمون اتصال",v->runDiagnostic());diagnosticValue=label("هنوز آزمونی اجرا نشده است.",12,muted,false);root.addView(diagnosticValue,lp(8));
        section("امنیت و تماس امن");
        card("⬡","بررسی امنیت گوشی","تنظیمات امنیتی اندروید و ابزارهای محافظت نصب‌شده را باز کنید.","باز کردن تنظیمات امنیت",v->open(new Intent("android.settings.SECURITY_SETTINGS")));
        LinearLayout info=box(Color.rgb(30,29,48),Color.rgb(21,25,43),Color.rgb(75,75,111));info.setPadding(dp(17),dp(16),dp(17),dp(17));root.addView(info,lp(12));info.addView(label("تماس امن؛ واقعیت بدون اغراق",15,ink,true));info.addView(label("اپ عادی نمی‌تواند تماس یا پیامک اپراتور را رمزگذاری کند یا شنود را قطعی متوقف کند. برای مکالمهٔ محرمانه از پیام‌رسان معتبر با رمزگذاری سرتاسری استفاده کنید. این برنامه تماس‌ها را ضبط یا بررسی نمی‌کند.",13,muted,false),lp(8));
        TextView footer=label("بدون دسترسی گسترده  •  بدون پایش پس‌زمینه  •  کنترل دست شماست",11,muted,false);footer.setGravity(Gravity.CENTER);root.addView(footer,lp(22));
    }
    private LinearLayout box(int a,int b,int stroke){LinearLayout l=new LinearLayout(this);l.setOrientation(1);l.setBackground(panel(a,b,stroke));return l;}
    private void section(String s){TextView t=label(s.toUpperCase(),12,muted,true);t.setGravity(Gravity.RIGHT);root.addView(t,lp(23));}
    private void card(String icon,String title,String desc,String action,View.OnClickListener click){LinearLayout c=box(Color.rgb(19,27,47),Color.rgb(15,23,41),Color.rgb(39,54,81));c.setPadding(dp(16),dp(15),dp(16),dp(15));root.addView(c,lp(11));TextView heading=label(icon+"   "+title,17,ink,true);c.addView(heading);c.addView(label(desc,13,muted,false),lp(7));Button button=new Button(this);button.setText(action);button.setTextColor(cyan);button.setTextSize(13);button.setAllCaps(false);button.setBackground(panel(Color.rgb(20,51,60),Color.rgb(20,43,57),Color.rgb(49,101,106)));c.addView(button,lp(12));button.setOnClickListener(click);}
    private String connectionName(){try{ConnectivityManager cm=(ConnectivityManager)getSystemService(CONNECTIVITY_SERVICE);NetworkCapabilities n=cm.getNetworkCapabilities(cm.getActiveNetwork());if(n==null)return "اتصالی نیست";String t=n.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)?"وای‌فای":n.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)?"دادهٔ همراه":n.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)?"اترنت":"شبکهٔ فعال";return n.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)?t+" · اینترنت آماده":"اتصال برقرار · اینترنت تأییدنشده";}catch(Exception e){return "وضعیت نامشخص";}}
    private String memorySummary(){try{ActivityManager.MemoryInfo m=new ActivityManager.MemoryInfo();((ActivityManager)getSystemService(ACTIVITY_SERVICE)).getMemoryInfo(m);return String.format(java.util.Locale.getDefault(),"%.1f GB",m.availMem/1073741824.0);}catch(Exception e){return "—";}}
    private void openStorage(){try{if(Build.VERSION.SDK_INT>=Build.VERSION_CODES.O)startActivity(new Intent("android.os.storage.action.MANAGE_STORAGE"));else startActivity(new Intent("android.settings.INTERNAL_STORAGE_SETTINGS"));}catch(Exception e){startActivity(new Intent(android.provider.Settings.ACTION_SETTINGS));}}
    private void runDiagnostic(){diagnosticButton=null;diagnosticValue.setText("در حال بررسی اتصال امن…");worker.execute(()->{long dnsStart=System.currentTimeMillis();boolean dns=false,https=false;long dnsMs=0,httpMs=0;try{java.net.InetAddress.getByName("connectivitycheck.gstatic.com");dns=true;dnsMs=System.currentTimeMillis()-dnsStart;}catch(Exception ignored){}try{long start=System.currentTimeMillis();HttpsURLConnection c=(HttpsURLConnection)new URL("https://connectivitycheck.gstatic.com/generate_204").openConnection();c.setConnectTimeout(4500);c.setReadTimeout(4500);c.setUseCaches(false);c.setRequestMethod("GET");int code=c.getResponseCode();httpMs=System.currentTimeMillis()-start;https=(code>=200&&code<400);c.disconnect();}catch(Exception ignored){}final String result=(dns?"DNS ✓  "+dnsMs+"ms":"DNS ناموفق")+"\n"+(https?"HTTPS ✓  "+httpMs+"ms":"دسترسی HTTPS ناموفق؛ احتمالاً شبکه محدود است");runOnUiThread(()->{if(diagnosticValue!=null)diagnosticValue.setText(result);});});}
    @Override protected void onResume(){super.onResume();if(connectionValue!=null)connectionValue.setText(connectionName());if(memoryValue!=null)memoryValue.setText(memorySummary());}
    @Override protected void onDestroy(){worker.shutdownNow();super.onDestroy();}
}
