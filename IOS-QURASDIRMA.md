# GO ROUTE Partner (kuryer tətbiqi): iOS (App Store) quraşdırması

Mac və iPhone lazım deyil. Tətbiq Codemagic buludunda qurulur və TestFlight-a yüklənir.

## Əvvəlcə lazım olanlar
1. **Apple Developer üzvlüyü** (99 $/il). GO ROUTE MMC-nin D-U-N-S nömrəsi var, ona görə **Organization** kimi qeydiyyatdan keçin (müştəri tətbiqi ilə eyni hesab).
2. **Bundle ID:** developer.apple.com → Certificates, Identifiers & Profiles → Identifiers → + → App IDs → `com.goroute.kuryer` (Explicit). Əlavə capability seçmək lazım deyil.
3. **App Store Connect-də tətbiq yarat:** Apps → + → New App → ad `GO ROUTE Partner`, əsas dil Azerbaijani (yoxdursa English), Bundle ID `com.goroute.kuryer`, SKU `goroute-kuryer`.
4. **App Store Connect API açarı** (müştəri tətbiqi üçün artıq yaratmısınızsa, eynisini işlədin): Users and Access → Integrations → Team Keys → + (rol: App Manager). `.p8` faylını yükləyin, Key ID və Issuer ID-ni qeyd edin.

## Codemagic
1. codemagic.io → GitHub ilə daxil olun → Add application → `go-route-kuryer` → "codemagic.yaml" seçin.
2. Teams → Integrations → Apple Developer Portal → Connect: yuxarıdakı açarı yükləyin, adı **`GoRoute-ASC`** yazın (müştəri tətbiqi ilə eyni ad, bir dəfə kifayətdir).
3. Build → workflow `ios-release` → Start new build.
4. Uğurlu olarsa tətbiq 10–30 dəqiqə sonra TestFlight-da görünür.

## Nə hazırdır
- Bundle ID `com.goroute.kuryer`, ad `GO ROUTE Partner`, ikon 1024×1024 (`resources/icon.png`, `icon-512.png`-dən böyüdülüb; 1024 olan orijinalı varsa əvəz edin).
- Məkan, kamera, şəkil kitabxanası icazə mətnləri Azərbaycan dilində.
- Sifariş və bildiriş səsləri (`sifaris-sesi.mp3`, `bildiris-sesi.mp3`) tətbiqin içinə qoyulur.
- Google ilə giriş düymələri yalnız iOS tətbiqində gizlədilir (Apple qaydası 4.8). Android və veb versiyada dəyişiklik yoxdur. Kuryer email və şifrə ilə qeydiyyatdan keçir.
- Hesabı silmə tətbiqin içində var (Hesab → "Hesabı sil"), Apple bunu tələb edir.

## App Review üçün vacib
- **Test hesabı:** App Store Connect → App Review Information → Sign-in required: bir test kuryer hesabının email və şifrəsini yazın. Hesab admin tərəfindən təsdiqlənməlidirsə, əvvəlcədən təsdiqləyin, yoxsa yoxlayıcı içəri girə bilməz və tətbiq rədd edilir.
- **Qeyd (Notes):** "Bu, GO ROUTE çatdırılma platformasının kuryerləri üçün tətbiqdir. Kuryer sifarişi qəbul edir, xəritədə restorana və müştəriyə marşrutu izləyir, qazancını görür." kimi qısa izah yazın.

## Yoxlanmalı və gələcəkdə ediləcək
- **Google Maps açarı:** iOS-da səhifə `capacitor://localhost` ünvanından açılır. Açarda HTTP referrer məhdudiyyəti varsa `capacitor://localhost/*` əlavə edin, yoxsa xəritə boş qala bilər.
- **Push bildirişlər:** veb bildirişlər iOS tətbiqində işləmir. Tətbiq bağlı olanda yeni sifariş xəbəri üçün sonra `@capacitor/push-notifications` və APNs açarı lazımdır. Kuryer üçün bu vacibdir.
- **Arxa planda məkan:** hazırda yalnız tətbiq açıq olanda məkan alınır ("When In Use"). Bu, App Review üçün ən təhlükəsiz variantdır.
- **Ekran şəkilləri:** App Store 6,9" iPhone ölçüsü istəyir (1320×2868). Repodakı `screen-*.png` Android ölçüsündədir, ayrıca hazırlanmalıdır.
- **Məxfilik siyasəti ünvanı:** https://seymur048ibrahimov-wq.github.io/go-route-kuryer/privacy-policy.html
