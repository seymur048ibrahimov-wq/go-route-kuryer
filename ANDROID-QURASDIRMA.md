# GO ROUTE Partner — native Android (sifariş səsi bağlı tətbiqdə də çalır)

Nə dəyişir: kuryer tətbiqi Google Play-də artıq veb qabığı (TWA) yox, **native Android tətbiqi** olur.
Sifariş gələndə telefon kilidli olsa və tətbiq bağlı olsa belə, sifariş səsi **qəbul / imtina / başqası qəbul edənə qədər** (ən çox 60 saniyə) dövrə ilə çalır.

- Başqa kuryer qəbul edəndə → bütün digər kuryerlərdə səs kəsilir.
- Bir kuryer imtina edəndə → yalnız onda kəsilir, digərlərində çalmağa davam edir.
- Tətbiqin görünüşü və məntiqi eyni qalır: tətbiq GitHub Pages saytını yükləyir, yəni saytı yeniləyəndə kuryerlərə dərhal çatır (Play-ə yenidən yükləmək lazım deyil).
- Native hissə (səs, bildiriş) yalnız bir dəfə qurulur.

## 1) google-services.json (Firebase) — bir dəfəlik
1. https://console.firebase.google.com → layihə **GOROUTE** (ID: `bkaugo`) → ⚙️ Project settings → **Add app → Android**.
2. Package name: `com.goroute.kuryer` → Register. Digər addımları keçin.
3. **google-services.json** faylını yükləyin.
4. GitHub → `go-route-kuryer` reposu → **Add file → Upload files** → həmin faylı repo-nun **ən üst qovluğuna** yükləyin (adı dəyişməsin) → Commit.

## 2) Serveri yeniləyin (push funksiyası) — bir dəfəlik
Google Cloud Shell-də `go-route-admin` reposunda: `sh deploy-push.sh`
(Bu, yeni sifariş "data" mesajını və "sifariş bağlandı" mesajını aktiv edir.)

## 3) Codemagic-də build
1. Codemagic → `go-route-kuryer` repo → workflow **GO ROUTE Partner Android (AAB)**.
2. Teams → Code signing identities → **Android keystores** → köhnə PWABuilder kuryer paketindəki `signing.keystore`-u yükləyin
   (şifrə və alias `signing-key-info.txt`-dədir). Reference name: `goroute_kuryer_keystore`.
   (Play-ə ilk yüklənən açarla eyni olmalıdır, yoxsa Google qəbul etmir.)
3. `codemagic.yaml`-da `VERSION_CODE_BASE` Play-dəki ən son versionCode-dan **böyük** olmalıdır (indi 200).
4. **Start new build** → bitəndə `app-release.aab` faylını yükləyin.

## 4) Google Play
Play Console → GO ROUTE Partner → Closed testing (və ya Production) → **Create new release** → `.aab` faylını yükləyin → Review → Rollout.
Data safety bölməsində: bildirişlər və yer (yalnız tətbiq açıq olanda) artıq bəyan olunub — dəyişiklik lazım deyil.

## 5) Telefonda yoxlama
1. Yeni versiyanı Play-dən yeniləyin, açın, e-poçt və şifrə ilə daxil olun (Google ilə giriş native versiyada gizlədilir).
2. Bildiriş icazəsini verin.
3. 🔔 Bildirişlər panelində: **🔊 Sifariş səsini yoxla** (səs dövrə ilə çalmalıdır), **🔋 Batareya məhdudiyyətini söndür**.
4. **Xiaomi / Redmi / Samsung / Oppo**: Ayarlar → Tətbiqlər → GO ROUTE Partner → **Avtomatik başlama (Autostart) = açıq**, Batareya = **Məhdudiyyətsiz**. Bu olmasa telefon tətbiq bağlı olanda push-u gecikdirə və ya kəsə bilər.
5. Admin paneldə **Hamını aktiv et** → sifariş yaradın → tətbiq bağlıykən səs çalmalıdır.

## Məhdudiyyətlər
- Səs "həyəcan siqnalı" səs səviyyəsi ilə çalır (telefonun alarm səsi tam aşağı olmamalıdır).
- iOS-da bu mümkün deyil (Apple arxa fonda belə səsə icazə vermir) — iOS-da yalnız adi push bildirişi.
- Tətbiq "Force stop" edilibsə (Ayarlarda zorla dayandırılıb), telefon açılana qədər heç bir push gəlmir.
