// GO ROUTE Partner — native Android qabığı üçün köməkçi.
//   node scripts/android-setup.js prepare   → capacitor.config.json-a Android ayarlarını əlavə edir ("cap add android"-dan ƏVVƏL)
//   node scripts/android-setup.js patch     → yaranmış android/ layihəsinə native sifariş-səsi kodunu, icazələri və Firebase-i əlavə edir ("cap add android"-dan SONRA)
// Mühit dəyişənləri (patch): ANDROID_VERSION_CODE, ANDROID_VERSION_NAME
const fs = require('fs');
const path = require('path');

const root = path.join(__dirname, '..');
const step = process.argv[2];
const SITE = 'https://seymur048ibrahimov-wq.github.io/go-route-kuryer/';

function read(p) { return fs.readFileSync(p, 'utf8'); }
function write(p, s) { fs.mkdirSync(path.dirname(p), { recursive: true }); fs.writeFileSync(p, s); }

if (step === 'prepare') {
  const p = path.join(root, 'capacitor.config.json');
  const c = JSON.parse(read(p));
  // Tətbiq saytı canlı yükləyir: hər yeniləmə (GitHub-a push) kuryerə dərhal çatır, Google Maps açarı və
  // Firebase "authorized domain" qaydaları dəyişmir. Native hissə (sifariş səsi) yenə də işləyir.
  c.server = {
    url: SITE,
    androidScheme: 'https',
    cleartext: false,
    allowNavigation: ['seymur048ibrahimov-wq.github.io', '*.googleapis.com', '*.gstatic.com', '*.firebaseapp.com', '*.google.com', '*.firebaseio.com']
  };
  c.android = { appendUserAgent: ' GoRouteNative', allowMixedContent: false, backgroundColor: '#000000' };
  write(p, JSON.stringify(c, null, 2) + '\n');
  console.log('capacitor.config.json Android üçün hazırdır');
  process.exit(0);
}

if (step === 'patch') {
  const app = path.join(root, 'android', 'app');
  if (!fs.existsSync(app)) { console.error('android/app tapılmadı — əvvəl "npx cap add android" işlədin'); process.exit(1); }
  const tpl = path.join(root, 'native-android');
  const pkgDir = path.join(app, 'src/main/java/com/goroute/kuryer');

  // 1) Java faylları (MainActivity-ni əvəz edir)
  for (const f of fs.readdirSync(path.join(tpl, 'java'))) {
    fs.copyFileSync(path.join(tpl, 'java', f), path.join(pkgDir, f));
  }
  // 2) Səs faylı və ikon
  fs.mkdirSync(path.join(app, 'src/main/res/raw'), { recursive: true });
  fs.copyFileSync(path.join(tpl, 'order_sound.mp3'), path.join(app, 'src/main/res/raw/order_sound.mp3'));
  fs.mkdirSync(path.join(app, 'src/main/res/drawable'), { recursive: true });
  fs.copyFileSync(path.join(tpl, 'res/drawable/ic_stat_order.xml'), path.join(app, 'src/main/res/drawable/ic_stat_order.xml'));

  // 3) AndroidManifest.xml
  const mp = path.join(app, 'src/main/AndroidManifest.xml');
  let m = read(mp);
  if (!m.includes('OrderMessagingService')) {
    const comp = `
        <service android:name=".OrderMessagingService" android:exported="false">
            <intent-filter>
                <action android:name="com.google.firebase.MESSAGING_EVENT" />
            </intent-filter>
        </service>
        <receiver android:name=".RejectReceiver" android:exported="false" />
        <service android:name=".OnlineService" android:exported="false" android:foregroundServiceType="location" />
        <meta-data android:name="com.google.firebase.messaging.default_notification_channel_id" android:value="goroute_general" />
        <meta-data android:name="com.google.firebase.messaging.default_notification_icon" android:resource="@drawable/ic_stat_order" />
    </application>`;
    m = m.replace('</application>', comp);
    const perms = `
    <uses-permission android:name="android.permission.POST_NOTIFICATIONS" />
    <uses-permission android:name="android.permission.VIBRATE" />
    <uses-permission android:name="android.permission.FOREGROUND_SERVICE" />
    <uses-permission android:name="android.permission.FOREGROUND_SERVICE_LOCATION" />
    <uses-permission android:name="android.permission.ACCESS_FINE_LOCATION" />
    <uses-permission android:name="android.permission.ACCESS_COARSE_LOCATION" />
    <uses-feature android:name="android.hardware.location.gps" android:required="false" />
</manifest>`;
    m = m.replace('</manifest>', perms);
    write(mp, m);
  }

  // 4) Gradle: Firebase Messaging + versiya
  const gp = path.join(app, 'build.gradle');
  let g = read(gp);
  if (!g.includes('firebase-messaging')) {
    g = g.replace("implementation project(':capacitor-cordova-android-plugins')",
      "implementation project(':capacitor-cordova-android-plugins')\n    implementation platform('com.google.firebase:firebase-bom:33.7.0')\n    implementation 'com.google.firebase:firebase-messaging'");
  }
  if (!g.includes('play-services-auth:')) {
    g = g.replace("implementation project(':capacitor-cordova-android-plugins')",
      "implementation project(':capacitor-cordova-android-plugins')\n    implementation 'com.google.android.gms:play-services-auth:21.2.0'");
  }
  if (!g.includes('googleid')) {
    g = g.replace("implementation project(':capacitor-cordova-android-plugins')",
      "implementation project(':capacitor-cordova-android-plugins')\n    implementation 'androidx.credentials:credentials:1.3.0'\n    implementation 'androidx.credentials:credentials-play-services-auth:1.3.0'\n    implementation 'com.google.android.libraries.identity.googleid:googleid:1.1.1'");
  }
  // İmza (Codemagic "android_signing" CM_KEYSTORE_* dəyişənlərini verir). Play-ə yüklənən köhnə tətbiqin
  // yükləmə (upload) açarı ilə imzalanmalıdır.
  if (process.env.CM_KEYSTORE_PATH && !g.includes('signingConfigs')) {
    g = g.replace('    buildTypes {\n        release {',
`    signingConfigs {
        release {
            storeFile file(System.getenv("CM_KEYSTORE_PATH"))
            storePassword System.getenv("CM_KEYSTORE_PASSWORD")
            keyAlias System.getenv("CM_KEY_ALIAS")
            keyPassword System.getenv("CM_KEY_PASSWORD")
        }
    }
    buildTypes {
        release {
            signingConfig signingConfigs.release`);
  }
  const vc = process.env.ANDROID_VERSION_CODE || '200';
  const vn = process.env.ANDROID_VERSION_NAME || '2.0.0';
  g = g.replace(/versionCode \d+/, 'versionCode ' + vc).replace(/versionName "[^"]*"/, 'versionName "' + vn + '"');
  write(gp, g);

  // minSdk 24: Play-in avtomatik qoruması (Protect with Play) SDK 24+ tələb edir
  const vgp = path.join(path.dirname(app), 'variables.gradle');
  if (fs.existsSync(vgp)) {
    let vg = read(vgp);
    vg = vg.replace(/minSdkVersion\s*=\s*\d+/, 'minSdkVersion = 24');
    // Google Play 2026: hədəf API səviyyəsi ən azı 36 olmalıdır
    vg = vg.replace(/compileSdkVersion\s*=\s*\d+/, 'compileSdkVersion = 36').replace(/targetSdkVersion\s*=\s*\d+/, 'targetSdkVersion = 36');
    write(vgp, vg);
  }
  // API 36 üçün AGP 8.9.1+ lazımdır (Gradle 8.11.1 ilə uyğundur)
  const rbp = path.join(path.dirname(app), 'build.gradle');
  if (fs.existsSync(rbp)) {
    let rb = read(rbp);
    rb = rb.replace(/com\.android\.tools\.build:gradle:[0-9.]+/, 'com.android.tools.build:gradle:8.9.1');
    write(rbp, rb);
  }

  // 5) google-services.json mütləq lazımdır (Firebase → Android tətbiqi com.goroute.kuryer)
  const gs = path.join(app, 'google-services.json');
  if (process.env.GOOGLE_SERVICES_JSON) { write(gs, process.env.GOOGLE_SERVICES_JSON); }
  else if (fs.existsSync(path.join(root, 'google-services.json'))) { fs.copyFileSync(path.join(root, 'google-services.json'), gs); }
  if (!fs.existsSync(gs)) { console.error('XƏTA: google-services.json yoxdur. ANDROID-QURASDIRMA.md-dəki 1-ci addıma baxın.'); process.exit(1); }
  console.log('Android layihəsi hazırdır (versionCode ' + vc + ', versionName ' + vn + ')');
  process.exit(0);
}

console.error('İstifadə: node scripts/android-setup.js prepare|patch');
process.exit(1);
