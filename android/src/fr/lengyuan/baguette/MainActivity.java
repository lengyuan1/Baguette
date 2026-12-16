package fr.lengyuan.baguette;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/** L'unique activite : une vue plein ecran, plus une boite de dialogue pour se connecter. */
public class MainActivity extends Activity {

    private VueBaguette vue;
    private AlertDialog dialogue;
    private EditText champCode;
    private EditText champIp;

    @Override
    protected void onCreate(Bundle etat) {
        super.onCreate(etat);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        vue = new VueBaguette(this);
        verrouillerWifi();
        vue.surDemandeConnexion(new Runnable() {
            @Override
            public void run() {
                ouvrirConnexion();
            }
        });
        vue.surDemandeMaj(new Runnable() {
            @Override
            public void run() {
                verifierMaj(true);
            }
        });
        vue.surHoteTrouve(new Runnable() {
            @Override
            public void run() {
                if (champIp != null && champIp.getText().toString().trim().isEmpty()) {
                    champIp.setText(vue.hoteIp());
                }
            }
        });
        setContentView(vue);
        appliquerPleinEcran();

        SharedPreferences prefs = getSharedPreferences("baguette", Context.MODE_PRIVATE);
        String ip = prefs.getString("ip", "");
        String code = prefs.getString("code", "");
        // Permet de lancer l'appli depuis un script : --es ip 10.0.2.2 --es code 1234
        if (getIntent() != null && getIntent().getStringExtra("ip") != null) {
            ip = getIntent().getStringExtra("ip");
            code = getIntent().getStringExtra("code");
        }
        if (ip != null && ip.length() > 0 && code != null && code.length() == 4) {
            vue.connecterA(ip, code);
        }

        // Verification silencieuse au demarrage, puis toutes les six heures.
        vue.postDelayed(new Runnable() {
            @Override
            public void run() {
                verifierMaj(false);
            }
        }, 1500);

        // Crochet de test : --es majurl https://... lance le telechargement tout de suite.
        if (getIntent() != null && getIntent().getStringExtra("majurl") != null) {
            MiseAJour.installer(this, getIntent().getStringExtra("majurl"));
        }
    }

    // ------------------------------------------------------------- mise a jour

    private android.net.wifi.WifiManager.WifiLock verrouWifi;

    /**
     * Empeche le Wi-Fi de passer en economie d'energie pendant l'utilisation : sans ca le
     * systeme endort la radio entre deux paquets et le curseur avance par a-coups.
     */
    private void verrouillerWifi() {
        try {
            android.net.wifi.WifiManager wifi = (android.net.wifi.WifiManager)
                    getApplicationContext().getSystemService(Context.WIFI_SERVICE);
            if (wifi != null) {
                verrouWifi = wifi.createWifiLock(
                        android.net.wifi.WifiManager.WIFI_MODE_FULL_HIGH_PERF, "baguette:visee");
                verrouWifi.setReferenceCounted(false);
                verrouWifi.acquire();
            }
        } catch (RuntimeException ignore) {
            // sans verrou on marche quand meme, juste un peu moins regulier
        }
    }

    private boolean majEnCours;
    private String majEnAttente;

    private void verifierMaj(final boolean explicite) {
        if (majEnCours) {
            return;
        }
        majEnCours = true;
        if (explicite) {
            Toast.makeText(this, "正在检查更新…", Toast.LENGTH_SHORT).show();
        }
        MiseAJour.verifier(new MiseAJour.Ecoute() {
            @Override
            public void surNouvelleVersion(String version, String url, long taille) {
                majEnCours = false;
                proposerMaj(version, url, taille);
            }

            @Override
            public void surAJour(String version) {
                majEnCours = false;
                if (explicite) {
                    Toast.makeText(MainActivity.this, "已经是最新版本 v" + version,
                            Toast.LENGTH_SHORT).show();
                }
            }

            @Override
            public void surEchec(String raison) {
                majEnCours = false;
                if (explicite) {
                    Toast.makeText(MainActivity.this, "检查更新失败：" + raison,
                            Toast.LENGTH_LONG).show();
                }
            }
        });
    }

    private void proposerMaj(final String version, final String url, long taille) {
        String poids = taille > 0
                ? String.format(java.util.Locale.US, " · 约 %.0f Ko", taille / 1024.0)
                : "";
        new AlertDialog.Builder(this)
                .setTitle("发现新版本 v" + version)
                .setMessage("当前是 v" + MiseAJour.VERSION + poids
                        + "\n\n点「更新」会自动下载并打开安装。配对码和设置都会保留，"
                        + "不用重新配一次。")
                .setNegativeButton("稍后", null)
                .setPositiveButton("更新", new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface d, int w) {
                        lancerMaj(url);
                    }
                })
                .show();
    }

    private void lancerMaj(String url) {
        if (!MiseAJour.peutInstaller(this)) {
            majEnAttente = url;
            new AlertDialog.Builder(this)
                    .setTitle("还差一步：允许安装")
                    .setMessage("Android 要求先允许 Baguette 安装应用。\n\n"
                            + "下一页把「允许来自此来源的应用」打开，然后按返回键回来，"
                            + "我会自动接着下载。")
                    .setNegativeButton("知道了", null)
                    .show();
            MiseAJour.demanderAutorisation(this);
            return;
        }
        MiseAJour.installer(this, url);
        Toast.makeText(this, "正在下载，下载完会自动弹出安装", Toast.LENGTH_LONG).show();
    }

    private void appliquerPleinEcran() {
        if (Build.VERSION.SDK_INT >= 30) {
            getWindow().setDecorFitsSystemWindows(false);
            WindowInsetsController geste = getWindow().getInsetsController();
            if (geste != null) {
                geste.hide(WindowInsets.Type.statusBars() | WindowInsets.Type.navigationBars());
                geste.setSystemBarsBehavior(
                        WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            }
        } else {
            getWindow().getDecorView().setSystemUiVisibility(
                    View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                            | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                            | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                            | View.SYSTEM_UI_FLAG_FULLSCREEN
                            | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION);
        }
        vue.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override
            public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                int haut;
                int bas;
                if (Build.VERSION.SDK_INT >= 30) {
                    android.graphics.Insets i = insets.getInsets(
                            WindowInsets.Type.statusBars() | WindowInsets.Type.displayCutout());
                    android.graphics.Insets n = insets.getInsets(WindowInsets.Type.navigationBars());
                    haut = i.top;
                    bas = n.bottom;
                } else {
                    haut = insets.getSystemWindowInsetTop();
                    bas = insets.getSystemWindowInsetBottom();
                }
                vue.definirMarges(haut, Math.max(bas, (int) (10 * getResources()
                        .getDisplayMetrics().density)));
                return insets;
            }
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (vue != null) {
            vue.reveiller();
        }
        if (majEnAttente != null && MiseAJour.peutInstaller(this)) {
            String url = majEnAttente;
            majEnAttente = null;
            MiseAJour.installer(this, url);
            Toast.makeText(this, "正在下载更新，下载完会自动弹出安装", Toast.LENGTH_LONG).show();
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (vue != null) {
            vue.endormir();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (verrouWifi != null && verrouWifi.isHeld()) {
            verrouWifi.release();
        }
        if (vue != null) {
            vue.reseau().quitter();
            vue.reseau().arreter();
        }
    }

    @Override
    public boolean onKeyDown(int code, KeyEvent evenement) {
        if (code == KeyEvent.KEYCODE_BACK && vue != null && vue.enCalibrage()) {
            vue.abandonnerCalibrage();
            return true;
        }
        return super.onKeyDown(code, evenement);
    }

    // ------------------------------------------------------------- dialogue

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private void ouvrirConnexion() {
        float d = getResources().getDisplayMetrics().density;
        LinearLayout boite = new LinearLayout(this);
        boite.setOrientation(LinearLayout.VERTICAL);
        boite.setPadding(dp(22), dp(18), dp(22), dp(6));

        TextView intro = new TextView(this);
        intro.setText("1. 在电脑上双击 Baguette 服务端\n2. 手机和电脑连同一个 Wi-Fi\n"
                + "3. 填入电脑窗口里显示的 4 位配对码");
        intro.setTextSize(13);
        intro.setTextColor(0xFF8A93A0);
        intro.setLineSpacing(dp(4), 1f);
        boite.addView(intro);

        TextView etiquetteCode = new TextView(this);
        etiquetteCode.setText("配对码");
        etiquetteCode.setTextSize(11);
        etiquetteCode.setTextColor(0xFF8A93A0);
        etiquetteCode.setPadding(0, dp(16), 0, dp(6));
        boite.addView(etiquetteCode);

        champCode = new EditText(this);
        champCode.setHint("0000");
        champCode.setInputType(InputType.TYPE_CLASS_NUMBER);
        champCode.setTextSize(20);
        champCode.setGravity(Gravity.CENTER);
        champCode.setLetterSpacing(0.25f);
        champCode.setBackground(fondChamp());
        champCode.setPadding(dp(12), dp(10), dp(12), dp(10));
        boite.addView(champCode, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        TextView etiquetteIp = new TextView(this);
        etiquetteIp.setText("电脑地址（自动搜索可留空）");
        etiquetteIp.setTextSize(11);
        etiquetteIp.setTextColor(0xFF8A93A0);
        etiquetteIp.setPadding(0, dp(16), 0, dp(6));
        boite.addView(etiquetteIp);

        champIp = new EditText(this);
        champIp.setHint("192.168.1.20");
        champIp.setInputType(InputType.TYPE_CLASS_TEXT);
        champIp.setTextSize(15);
        champIp.setSingleLine(true);
        champIp.setBackground(fondChamp());
        champIp.setPadding(dp(12), dp(10), dp(12), dp(10));
        String dernier = getSharedPreferences("baguette", Context.MODE_PRIVATE)
                .getString("ip", "");
        if (dernier != null && dernier.length() > 0) {
            champIp.setText(dernier);
            champCode.setText(getSharedPreferences("baguette", Context.MODE_PRIVATE)
                    .getString("code", ""));
        }
        boite.addView(champIp, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        TextView astuce = new TextView(this);
        astuce.setText("提示：配对成功后，下次打开会自动连上");
        astuce.setTextSize(11);
        astuce.setTextColor(0xFF5E6672);
        astuce.setPadding(0, dp(12), 0, 0);
        boite.addView(astuce);

        dialogue = new AlertDialog.Builder(this)
                .setTitle("连接电脑")
                .setView(boite)
                .setNegativeButton("取消", null)
                .setNeutralButton("自动搜索", null)
                .setPositiveButton("连接", null)
                .create();
        dialogue.setOnShowListener(new android.content.DialogInterface.OnShowListener() {
            @Override
            public void onShow(android.content.DialogInterface d) {
                if (dialogue.getWindow() != null) {
                    dialogue.getWindow().setBackgroundDrawable(
                            new android.graphics.drawable.ColorDrawable(0xFF151A21));
                }
                Button positif = dialogue.getButton(AlertDialog.BUTTON_POSITIVE);
                positif.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        connecterDepuisDialogue();
                    }
                });
                Button neutre = dialogue.getButton(AlertDialog.BUTTON_NEUTRAL);
                neutre.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        vue.chercher();
                        champIp.setHint("正在搜索…");
                    }
                });
            }
        });
        dialogue.show();
        vue.chercher();
    }

    private void connecterDepuisDialogue() {
        String code = champCode.getText().toString().trim();
        String ip = champIp.getText().toString().trim();
        if (code.length() != 4) {
            champCode.setError("配对码是 4 位数字");
            return;
        }
        if (ip.length() == 0) {
            ip = vue.hoteIp();
        }
        if (ip == null || ip.length() == 0) {
            champCode.setError("还没找到电脑，请先点「自动搜索」或手动填地址");
            return;
        }
        InputMethodManager clavier = (InputMethodManager) getSystemService(
                Context.INPUT_METHOD_SERVICE);
        if (clavier != null) {
            clavier.hideSoftInputFromWindow(champCode.getWindowToken(), 0);
        }
        vue.connecterA(ip, code);
        if (dialogue != null) {
            dialogue.dismiss();
        }
    }

    private GradientDrawable fondChamp() {
        GradientDrawable fond = new GradientDrawable();
        fond.setColor(0xFF1C222B);
        fond.setCornerRadius(dp(12));
        fond.setStroke(dp(1), 0xFF2C3441);
        return fond;
    }
}
