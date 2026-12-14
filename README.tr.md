# HyperQCY

[English](README.md) · **Türkçe**

QCY kulaklıkları denetlemek için resmî olmayan, yalnızca Kotlin ile yazılmış bir Android
uygulaması. Kulaklığın Bluetooth LE protokolüyle doğrudan konuşur — QCY hesabı yok, analitik
yok, reklam yok.

> **Durum: kulaklık protokolü açısından özellik olarak eksiksiz, cihaz üzerinde doğrulama
> sınırlı.** Resmî QCY 4.0.7 uygulamasının belgelenmiş bir komutla gönderdiği her denetim A001
> için uygulanmıştır; JieLi RCSP yolu da açığa çıkardığı ayarları kapsar. Bir satır ancak
> bağlı kulaklık ilgili ayarı bildirdiğinde görünür. Özellikle JieLi yolu hâlâ gerçek donanımda
> doğrulanmayı bekliyor.

## Kapsam

Tek HyperQCY uygulaması, kulaklık kontrollerini ve isteğe bağlı olarak Xiaomi HyperOS'ta yerel
bağlantı sunumu ile Xiaomi Akıllı Merkez / MiLink entegrasyonu için bir LSPosed sistem köprüsünü
bir arada barındırır.

Kontroller, her biri yalnızca kulaklık bildirdiğinde gösterilir:

- **Durum** — iki kulakçığın / baş bandının ve şarj kutusunun pili, yazılım sürümü
- **Gürültü** — ANC / şeffaflık / kapalı, gürültü azaltma düzeyi ve ayarları, yapay zekâ gürültü
  azaltma (durum, kayıtlı profiller, önizleme), ortam uyarlaması, rüzgâr gürültüsü azaltma,
  odak modu
- **Ses** — parametrik ekolayzer (v1 ve v2 verisi, kulak başına bantlar, özel bantlar, ön ayar
  sayısı) ve panelinde parametrik EQ tanımlı olmayan modellerde (T13 ANC de bunlardan biri)
  ön ayarlı ve özel eğri destekli JieLi SDK on bantlı grafik ekolayzer,
  kulaklığın bildirdiği ekolayzere uyarlanmış **AutoEQ düzeltme profilleri**,
  müzik modu, uzamsal ses ve panel tanımlı modu, oynatma modu, denge, ses düzeyi, işitme sağlığı
- **Kontroller** — her iki kulakçıkta tek/çift/üçlü/uzun basış için dokunma eşlemesi, kafa
  hareketleri, dokunma testi, otomatik oynat/duraklat
- **Algılama** — takma algılama, kulak içi algılama ve hassasiyeti, kulakçık oturma kontrolü
- **Modlar** — oyun modu (ipuçlarıyla) / düşük gecikmeli ses, uyku modu, izleme
- **Bağlantı** — LDAC, çoklu bağlantı, eşleşme adı, eşleşmiş telefonlar, düşük gecikmeli kodek
- **Donanım** — LED göstergesi, ışık efekti, kutu ışığı / kulakçığımı bul flaşı, uyarı sesi
  düzeyi, otomatik kapanma, bekleme
- **Alarmlar** — zaman eşitlemeli kulaklık içi alarmlar
- **Bakım** — fabrika ayarlarına dönüş, eşleşmeyi temizleme, varsayılanlara sıfırlama

Sistem köprüsü; HyperOS bağlantı adası animasyonunu, arka plan bağlantı izleyicisini ve Akıllı
Merkez girişini ekler. Artık `com.xiaomi.bluetooth` taşımayan ROM'larda yerel ada kalmaz;
HyperQCY orada bağlantı kapsülünü kendisi çizer (aşağıya bakın).

Kasıtlı olarak **yok**: mağaza/hesap hizmetleri ya da kulaklık kontrolleri yerine tescilli
aktarımlar oldukları için QCY mağazası, hesap ve giriş, topluluk/sosyal özellikler, yazılım
güncellemesi, sesli uyarı paketi indirme, yerel müzik yükleme (kapalı bir SPP protokolü üzerinden
tescilli `.bin`) ve yalnızca QCY'nin sunucu tarafı kontrol panelinde bulunan ayarlar. Kulaklığa
ulaşan panel tanımlı seçiciler (uzamsal ses modu, oynatma modu) uygulamada etiket tablosu
olmadığından ham cihaz değerleriyle sunulur.

Topluluk: Geliştiricinin Telegram hesabı <https://t.me/mysellysenpai> ve yardım sohbeti
<https://t.me/mysellyschat>. İkisi de **Hakkında → Topluluk** bölümünden bağlantılıdır.

Hedef cihazlar: **QCY T13 ANC** ve **QCY H3 ANC**. T13 ANC, JieLi RCSP (servis `A002`)
üzerinden sürülür; aynı A001 GATT servisini açığa çıkaran diğer QCY modelleri de büyük olasılıkla
çalışır.

## Tasarım

```
app                 Compose arayüzü ve ekran durumu; protokol veya GATT kodu içermez
ui/designsystem     tasarım sistemi cephesi ve çeviriler; UI kitini bilen tek modül
core/protocol       saf Kotlin çerçeveleme, komutlar ve modeller; birim testleriyle
core/bluetooth      tarama, GATT bağlantısı ve üst düzey cihaz oturumu
hyperos/protocol    sistem köprüsünün kullandığı protokol kodekleri
hyperos/integration paylaşılan kulaklık modeli ve MiLink durum sözleşmeleri
hyperos/system-module LSPosed kancaları ve yerel HyperOS sunum köprüsü; uygulamaya paketlenir
```

Ekranlar bir bileşen ailesine doğrudan bağlanmak yerine küçük bir tasarım sistemi cephesi
(`ui/designsystem`) kullanır. Cephe [ZeroUI](https://github.com/yukonga/ZeroUI) kitine yönlendirir;
kit ya Miuix (HyperOS tarzı) ya da Material 3 çizer; **Hakkında → Arayüz stili** çalışma anında
ikisi arasında geçiş yapar ve seçim hatırlanır. İki aile de aynı kittan yayımlandığı için ekranlar
iki bileşen API'sinden de bağımsız kalır.

Arayüz metinleri İngilizce kaynak metinleriyle anahtarlanır ve cephede çevrilir; çevrilmemiş bir
metin basitçe İngilizceye döner. **Hakkında → Dil** Sistem, English ve Türkçe seçeneklerini sunar.

Cihaz seçicide arama alanı yoktur: liste kısadır ve reklamlar geldikçe yenilenir, bu yüzden
aranmasız da taranabilir kalır.

**Hakkında → Kart ayarları hedefi**, Akıllı Merkez kartının ayarlar girişinin nereye gideceğini
seçer. Xiaomi'nin kendi Bluetooth sayfası yalnızca Xiaomi'nin protokolünün bildirdiklerini
yansıtır — bir QCY kulaklıkta bu, pil ve medya ses düzeyidir — bu yüzden varsayılan HyperQCY'yi
açar; böylece kulaklığın bildirdiği her ayara sistem kartından ulaşılabilir.

En düşük Android sürümü 15'tir (API 35).

## Protokol

QCY'nin kendi geliştirdiği "A001" yığını komutları şöyle çerçeveler:

```
FF <len> <cmdId> <payloadLen> <payload...> [<cmdId> <payloadLen> <payload...>]...
```

`<len>` kendisinden sonraki baytları sayar. Bu yolda sağlama toplamı ve şifreleme yoktur. Pil
bildirimleri çerçevesizdir: üç bayt (sol, sağ, kutu); her baytın 7. biti şarj bayrağıdır.

JieLi tabanlı kulaklıklar (T13 ANC dahil) A001 servisi sunmaz. Bunlar JieLi RCSP üzerinden
sürülür: çerçeveler `FE DC BA <flags> <opcode> <len> <body> EF` biçimindedir ve `A002` servisi
üzerinden taşınır (yazma `00000001`, bildirim `00000002`). QCY'nin kendi ayarları `CUSTOM`
işlem kodu (255) üzerinden `[cmd][len][data…]` olarak taşınır; okumalar `FE 01 <cmd>` olarak
istenir. Eski yazılımlar durumu bunun yerine ADV bilgi öznitelikleriyle (`GET/SET_ADV_INFO`)
açar: pil tip 0'dır, geçerli gürültü modu tip 11'dir (`mode`, ardından min/maks/geçerli kazanç)
ve öznitelikler `[len = veri boyutu + 1][tip][veri…]` olarak paketlenir.

Tanımlayıcılar ve komut anlamları, kamuya dağıtılan QCY Android uygulamasından (sürüm 4.0.7)
türetilmiştir ve `core/protocol` içinde belgelenmiştir. Uygulama, v1/v2 parametrik EQ verisi için
32 ve 34 numaralı komutları, yeni JieLi dokunma eşlemeleri için 43 numaralı komutu ve eski JieLi
yazılımlarında ADV bilgi tip 2'yi kullanır. Panelinde parametrik EQ tanımlı olmayan modeller
eğrilerini bunun yerine JieLi SDK ekolayzerinde tutar; uygulama bunu `GET_SYS_INFO` /
`SET_SYS_INFO` (işlem kodları 7/8) üzerinden okur ve yazar: okuma gövdesi `FF 00 00 00 10`,
yazma ve bildirim gövdesi `FF 0C 04 <mode> <on işaretli dB kazancı>` biçimindedir; `-1` kullanıcı
eğrisini seçer ve bir ön ayar indeksi her bant için `0x7F` gönderir. A001'de düğme işlevleri
`0000000D` özelliği üzerinde çerçevesiz (düğme kimliği, işlev kimliği) çiftleridir; bu özelliği
taşımayan yazılımlar hareket başına tek bir özellik (`00000001`…`0000000A`) kullanır ve tek bir
işlev baytı tutar; ikisi de okunabilir ve yazılabilir. Uzamsal ses modu (komut 91) ve oynatma
modu (komut 55), anlamı kulaklığın kontrol paneli tarafından tanımlanan tek baytlık değerlerdir.

**AutoEQ.** Ses → AutoEQ, AutoEq'in QCY modelleri için yayımladığı parametrik düzeltme
eğrilerini paketler (`core/protocol/…/autoeq`). Uygulama, profilin biquad zincirini AutoEq'in
kendi filtre formülleri ve genlik denklemiyle 48 kHz'de değerlendirir, ardından sonucu bağlı
kulaklığın bildirdiği bantlarda — on SDK grafik ekolayzer bandı ya da 32/34 numaralı komut
bildiriminden gelen parametrik bantlar — örnekleyip kullanıcı eğrisi olarak yazar. Yüksek
düzeltmeler bir grup olarak aşağı kaydırılır; böylece uyum, cihazın ±8 dB (grafik) veya
±12,7 dB (parametrik) aralığında biçimini korur. Eşleşen model cihaz adından önceden seçilir ve
ANC açık varyantı tercih edilir; başka bir profil elle seçilebilir. Bir profil uygulandığında o
kulaklık için kaydedilir (kontrol uç noktasına göre anahtarlanır) ve her yeniden bağlanmadan kısa
bir süre sonra yeniden uygulanır; elle yapılan bir ekolayzer değişikliği veya **Kaydedilmiş
profili kaldır** bunu siler. Eğri verisi AutoEq'e aittir
(https://github.com/jaakkopasanen/AutoEq, MIT); her profil ölçüm koleksiyonunu belirtir.

**Panelden türetilen ekolayzer verisi.** Seçili bir ön ayar yalnızca indeksle bildirilir — SDK
ekolayzeri dolgu kazançları döndürür — bu yüzden Ses sayfası her ön ayarın eğrisini satıcı
kontrol panellerinin `sys_eq` tablolarından da çizer (`EqPanelPresets`; H3 ve T13 ANC için
2026-11-24'te yakalandı). Bu tablolar ayrıca bir ön ayar seçiliyken bant kaydırıcılarını besler;
böylece ilk elle düzenleme düz bir eğri yerine ön ayarın biçiminden başlar. H3'te panel, çoğu ön
ayar yedi bant bildirirken on bantlı 55 Hz – 22 kHz parametrik bir ızgara sunar; **Panel düzeni →
10 bantlı parametrik eğriyi kullan** bildirilen eğriyi panel ızgarasına yeniden uydurur (hedef
tepkiye karşı Gauss–Seidel geçişleri) ve böylece panelin her bandı düzenlenebilir. Denge, satıcının
50'nin merkez olduğu 0–100 yüzde ölçeğini kullanır; dokunma seçici yalnızca modelin panelinin
sunduğu işlevleri listeler (H3: kimlikler 0–7; T13 ANC: kimlikler 0–7 ve `0A`, "ANC modu" olarak
gösterilir).

## Derleme

Gereksinimler: JDK 21 ve API 37 kurulu bir Android SDK.

Miuix `mavenLocal` üzerinden tüketilir. Yerel kopyayı bir kez yayımlayın (tam koordinatlar için
`settings.gradle.kts` dosyasına bakın). Kök projede `publishToMavenLocal` görevi yoktur; bu
yüzden Android yayınları modül başına yapılır:

```sh
cd ~/miuix && ./gradlew \
  :miuix-core:publishAndroidPublicationToMavenLocal \
  :miuix-blur:publishAndroidPublicationToMavenLocal \
  :miuix-shader:publishAndroidPublicationToMavenLocal \
  :miuix-squircle:publishAndroidPublicationToMavenLocal \
  :miuix-ui:publishAndroidPublicationToMavenLocal \
  :miuix-preference:publishAndroidPublicationToMavenLocal \
  :miuix-icons:publishAndroidPublicationToMavenLocal
```

ZeroUI iki bileşen ailesini de sağlar (`com.zeroui:zeroui-kit`). Kitini de bir kez yayımlayın:

```sh
cd ~/ZeroUI && bash ./gradlew :kit:publishToMavenLocal -Pzeroui.version=0.1.0
```

LSPosed sistem köprüsü dahil tek HyperQCY APK'sını derleyin:

```sh
./gradlew :app:assembleDebug
```

Düşük RAM'li bir makinede Gradle belleksiz kalıyorsa:

```sh
./gradlew :app:assembleDebug --max-workers=2 -Dorg.gradle.jvmargs=-Xmx2g
```

APK `app/build/outputs/apk/debug/app-debug.apk` konumuna yazılır.

Sürüm derlemeleri aynı kod yolunu kullanır ve R8'i kapalı tutar: LSPosed kancaları ana bilgisayar
sınıflarını adlarıyla çözer, bu yüzden köprü yeniden adlandırılmamalıdır. Kendi anahtarınızla
imzalamak için depo kökünde (git tarafından yok sayılan) bir `keystore.properties` oluşturun:

```properties
storeFile=/absolute/path/to/hyperqcy.jks
storePassword=…
keyAlias=hyperqcy
keyPassword=…
```

```sh
./gradlew :app:assembleRelease
```

`keystore.properties` yoksa sürüm derlemesi hata ayıklama anahtarıyla imzalanır; bu, test
derlemelerini paylaşmak için yeterlidir. APK
`app/build/outputs/apk/release/app-release.apk` konumuna yazılır.

APK'yı kurun, LSPosed'de **HyperQCY**'yi etkinleştirin ve `com.android.bluetooth`,
`com.xiaomi.bluetooth` ve `com.milink.service` kapsamlarını açın. Modülü etkinleştirdikten sonra
yeniden başlatın.

Modülü etkinleştirdikten, güncelledikten veya devre dışı bıraktıktan sonra kancalanmış süreçler
değişiklikten önceki hâliyle çalışmaya devam edebilir ve yerel ada veya Akıllı Merkez kartı boş
kalabilir. **Hakkında → HyperOS servislerini yeniden başlat**, `com.android.bluetooth`,
`com.xiaomi.bluetooth` ve `com.milink.service` süreçlerinden kendilerini yeniden oluşturmalarını
ister; sistem bu kalıcı süreçleri yeniden başlatır ve modül temiz yüklenir. Her süreç yalnızca modül
içinde gerçekten çalışıyorsa yanıt verir, bu yüzden yanıtsız bir istek modülün orada etkin
olmadığı anlamına gelir. Root veya kabuk erişimi gerekmez. **Hakkında → Modül durumu** aynı
kontrolü salt okunur bir tanılama olarak çalıştırır ve bildirdiği yeteneklerle birlikte her süreci
listeler; böylece kısmi bir kurulum tam olarak hangi süreçte modülün eksik olduğunu gösterir.
**Hakkında → Dinamik adayı test et**, `com.xiaomi.bluetooth`'tan bağlı kulaklığı istek üzerine
sunmasını ister ve sistemin yanıtını bildirir (cihaz yok, sahiplik, ekran durumu, devre dışı
hızlı bağlantı istemi vb.). Daha yeni HyperOS derlemeleri kulaklık adasını `com.xiaomi.bluetooth`
üzerinden çizer; bu uygulamayı taşımayan ROM'lar aynı sunum kodunu `com.android.bluetooth` içinde
tutar ve modül orada barındırır; kabul kontrolü olarak yerel sahiplik deposunu kullanır. **Modül
durumu**, paketi bulunmayan bir süreci "Bu ROM'da kurulu değil" olarak işaretler; böylece eksik
kapsam girdisi bozuk bir modülle asla karıştırılmaz. **Hakkında → Bağlantı görünümü** Akıllı,
pil açılır penceresi, yalnızca ada (varsayılan) veya kapalı seçeneklerini belirler; uygulamanın
kendi kopyası arayüz yansımasıdır ve kancalanmış süreçler değeri paylaşılan modül tercihlerinde
saklar, böylece seçim yeniden başlatmadan sonra da kalır.

**Çizilen bağlantı adası.** Xiaomi kulaklık uygulaması kurulu değilken yerel kapsülü sahiplenen bir
süreç yoktur; bu durumda HyperQCY aynı kartı durum çubuğunun üzerine `TYPE_APPLICATION_OVERLAY`
ile boyar: durum çubuğunun altında kulaklık adının, sol/sağ/kutu pil göstergesinin ve üç küçük pil
ölçerin bulunduğu yuvarlak siyah bir kapsül; bağlanınca kayarak girer ve birkaç saniye sonra
solur. Bir kerelik **Diğer uygulamaların üzerinde göster** iznini gerektirir; **Hakkında →
Bağlantı animasyonu** iznin verilip verilmediğini gösterir, etkinleştirmek için sistem sayfasını
açar ve izin verildiğinde kapsülün önizlemesini gösterir. İzin yoksa uygulama Odak bildirimine
döner; HyperOS bunu kendi adasına kaldırabilir. `com.xiaomi.bluetooth` taşıyan ROM'larda bunun
yerine yerel ada kullanılır, böylece ikisi üst üste binmez. Uygulama dışında kurulan bağlantılar
`ACTION_ACL_CONNECTED` için bir manifest `BroadcastReceiver`'ı ile kapsanır (bu eylem örtük
yayın yasağından muaftır), böylece kapsül yine de görünür.

**Arka planda bağlı kalmak.** Kulaklık oturumu uygulama sürecinde yaşar ve Android arka plana
düşen bir süreci dakikalar içinde önbelleğe alıp öldürür — GATT bağlantısını, gönderilen
düğme/ANC bildirimlerini ve bağlantı adasının kaynak verisini de beraberinde götürür. Bu yüzden
bir oturum açıkken uygulama, kulaklığın adını taşıyan tek düşük önemli, sessiz bildirimli bir
`connectedDevice` ön plan hizmeti (`ConnectionKeepAliveService`) çalıştırır. Bağlanınca başlar,
bağlantı kesilince (ve oturumun görünüm modeliyle) durur; yani hiçbir zaman kalıcı bir arka plan
hizmeti değildir — bağlı kulaklık yokken bildirim de hizmet de yoktur.

**Telefon özellikleri.** Dört otomasyon kulaklıkta değil uygulamada çalışır; böylece eşdeğeri
olmayan yazılımlara sahip olanlar dahil desteklenen her modelde çalışırlar (örneğin H3'te uyku
modu komutu yoktur). **Telefon özellikleri** altında cihaz başına yapılandırılırlar:

- **Uyku zamanlayıcısı** — ses çalmayan (`AudioManager.isMusicActive`) seçilen dakika sayısından
  sonra uygulama oturumu kapatır. Kulaklık ardından kendi boşta kalma kuralıyla kapanır, yani bu
  yazılım uyku modu için güvenli bir vekildir.
- **Gürültü programı** — uygulamanın bir gürültü modu, dışında ise başka bir mod yazdığı günlük
  bir zaman aralığı (gece yarısını aşabilir). Modlar yalnızca aralık sınırlarında yeniden
  uygulanır, böylece kulaklığa her tikte yazılmaz.
- **Düşük pil uyarısı** — düşük pil olayı başına bir bildirim; her pil raporunda yinelenmemesi
  için %5 histerezis vardır. Bildirim izni gerektirir.
- **Cihaz başına profil** — geçerli gürültü modunu, ANC gücünü ve ekolayzer ön ayarını kaydeder ve
  her bağlantıdan sonra yeniden yazar. Yalnızca modelin gerçekten bildirdikleri saklanır;
  parametrik EQ'su olmayan bir kulaklık bunun yerine SDK grafik ekolayzer ön ayarını kaydeder.

Otomasyon durumu kontrol uç noktasına göre anahtarlanır, yani bir T13 ve bir H3 ayrı ayarlar
tutar. Motor oturumla birlikte yaşar ve bağlantı kesilince durur; saklanan yapılandırma bir
sonraki bağlantı için korunur.

**Yazılım taraması.** **Cihaz → Yazılım taraması** salt okunur bir tanılamadır: komut kimliği
başına bir durum okuması gönderir (JieLi RCSP'de `FE 01 <id>`, yoksa A001 okuma isteği), istek ve
yanıt çerçevelerini birebir kaydeder ve uygulamanın haricî dosya dizinine
(`Android/data/dev.hyperqcy/files/`) zaman damgalı bir metin raporu yazar; rapor `adb pull` ile
alınabilir veya sayfadan paylaşılabilir. Hiçbir yük göndermez, bu yüzden sıfırlama ve kalibrasyon
kimlikleri dahil hiçbir kimlik kulaklık durumunu değiştiremez. Varsayılan çalıştırma belgelenmiş her
kimliği kapsar; derin tarama belgelenmemiş bir yanıtın da yakalanması için 1–127 aralığını kapsar.
Rapor her kimlik için üç sonucu ayırır — *veri* (kulaklık bir değer döndürdü), *ack* (boş bir
çerçeveyle yanıtladı ve bu okuma için değeri yok) ve *yok* (hiç yanıt yok) — çünkü H3 sınıfı
yazılım desteklemediği her okumayı ACK'ler. Ayrıca çalışma sırasında kulaklığın gönderdiği durum
çerçevelerini de (durum `C1`, ADV bilgisi, `GET_SYS_INFO`) kaydeder: bu tür yazılımlarda pil,
düğme eşlemesi ve ANC durumu okuma yanıtında değil gerçekten orada gelir. Kulaklık yalnızca bir
nedeni olduğunda bildirdiği için tarama, süpürmeye başlamadan önce uygulamanın bağlantıda
gönderdiği aynı salt okunur durum el sıkışmasını yeniden gönderir ve yakalanan her çerçeveyi (pil,
gürültü durumu, düğme eşlemesi) ham baytlarının yanında çözer. JieLi'de derin bir çalıştırma her
ADV öznitelik tipini de (`GET_ADV_INFO`, tek tipi adlandıran bir maskeyle, tipler 0–31) süpürür ve
henüz çözmediği her tipin ham değerini yazdırır; böylece bir yazılımın taşıdığı ama satıcı
panelinin hiç açığa çıkarmadığı öznitelikler raporda görünür. Raporlar ayrıca karşılaştırılabilir:
en yeni çalıştırma otomatik olarak bir öncekiyle karşılaştırılır ve sayfadan herhangi iki kayıtlı
rapor karşılaştırılabilir. Taramayı çalıştırın, kulaklıkta tek bir ayarı değiştirin, tekrar
çalıştırın; değişen satır o ayarın hangi komut kimliğinde veya ADV özniteliğinde yaşadığını
söyler. Bunlar bir arada bir modelin gerçekte neyi desteklediğini gösterir; resmî uygulamanın
sunucu tarafı bir panelden sürdüğü donanımda uyku modu veya düğme eşlemesi gibi özellikleri
algılanabilir kılan da budur.

Bazı kulaklıklar iki Bluetooth kimliği açığa çıkarır: klasik ses adları (örneğin `QCY H3`) ve bir
satıcı kontrol uç noktası (`QCY H3 app`). Tarama listesi ikisini de **Medya sesi** ve **Uygulama
kontrolü** olarak etiketleyerek gösterir. HyperQCY GATT oturumunu her zaman kontrol uç noktasında
açar (klasik uç nokta genellikle reddeder) ve ses diğer adreste yaşıyorsa kancalanmış Bluetooth
sürecinden klasik A2DP bağlantısını kurmasını ister. API 35/36'da Android, bir profil bağlantısını
yalnızca `com.android.bluetooth` içindeki kodun başlatmasına izin verir; bu yüzden bu adım o süreç
için modülün etkin olmasını gerektirir; etkinse istek onaylanır ve uygulama ses bağlantısını
bildirir. Bu yoksa kontroller yine çalışır ama medya sistemin denetiminde kalır.

Sistem köprüsü HyperOS yerel bağlantı sunumunu ve MiLink cihaz yüzeylerini kullanır; karşılık gelen
Xiaomi hizmetlerini sağlamayan ROM'larda bu yüzeyleri ortaya çıkaramaz. H3 bağdaştırıcısı yalnızca
H3 adları için kaydedilir ve kulaklığın A002/RCSP servisini kullanır. Pil ve gürültü kontrolleri,
köprü geçerli bir H3 durum raporu aldıktan sonra kullanılabilir olur. H3 düğme eşlemesi 43
numaralı komuttan gelmez — bir yazılım taraması, bu okumanın 40 ms aralıkta bile boş ACK'lendiğini
gösterdi. Eşleme, `C1` işlem kodundaki `GET_ADV_INFO` yanıtı içinde ADV bilgi tip 2 olarak gelir —
durum el sıkışmasının kendisi yalnızca pili ve cihaz adını döndürür. İlk H3 yakalamasında bu yanıt
dört taraf taşıyordu (3, 5, 7 ve 9); her biri 1–5 ve 0x81–0x85 yuvalarına sahipti; kullanılmayan
yuvalar 128 (0x80), 0x0981 ise 127 taşıyordu. Yazmalar, satıcı uygulamasının
`setBtnClickFunction(side, key, function)` çağrısıyla aynı yönde, üç baytlık bir ADV bilgi üçlüsü
olarak gider; çünkü 43 numaralı komut biçimi iki baytlık bir çifttir ve tarafı taşıyamaz. Eşleme
hâlâ bilinmiyorsa **Dokunma kontrolleri** H3 için (ve herhangi bir JieLi modeli için) görünür
kalır: kulakçıklar standart hareketler için "Bildirilmedi — ayarlamak için dokunun" satırlarını
alır; gerçek düğmeleri satıcı paneli verisiyle adlandırılan ve numaralanan kulak üstü modeller ise
onları tanımlamayan bir hareket tablosu yerine "Düğme eşlemesi bildirilmedi" ve **Düğmeleri
yeniden oku** gösterir. Sayfa açıldığında eşlemeyi yeniden okur; **Düğmeleri yeniden oku** ise
yeniden bağlanmadan ister.

Biraz farklı bir zarf ile yanıt veren yazılımlar da okunur: düğme eşlemesi baştaki bir çift sayısı
baytını kabul eder, özel yanıt uzunluk baytı gövdeyi atmadan fazla sayabilir, kısa gürültü modu
öznitelikleri modu yine de verir (güç bilinmez) ve bir EQ eğrisi ana kazanç alanını atlayabilir.
T13 ANC gibi eski modellerin, resmî uygulama bunları sunucu tarafı bir panelden sürse bile gürültü
ve EQ kontrolünü açığa çıkarmasını sağlayan budur. ANC yazmaları her zaman model ailesinin
gerektirdiği taşıyıcıyı kullanır — 23 numaralı komut yalnızca yeni JieLi yazılımında, ADV bilgi
gürültü özniteliği eski JieLi'de — çünkü istenmeyen bir özel yanıt yazma yolu hakkında hiçbir şey
söylemez. Dokunma testi bir rapor sayacı gösterir ve her raporda 60 saniyelik sayacını yeniden
başlatır; aynı hareketin yinelenen dokunuşları dahil.

JieLi yazılımında Gürültü, Ses ve Dokunma satırları, kulaklık ilgili okumayı hiç yanıtlamadığında
bile erişilebilir kalır: satıcı uygulaması bu özellikleri okuma olmadan yazar. Gürültü ardından
mod anahtarını ve 100'den başlayan bir güç kaydırıcısını gösterir, Ses SDK grafik ekolayzerini,
Dokunma ise standart hareket kimliklerini gösterir; böylece bir düğme yine de atanabilir — her biri
kulaklık yanıt verene kadar "bildirilmedi" olarak işaretlenir. Her yazma bir yeniden okumayı
tetikler, yani cihaz yanıt verir vermez sayfa dolar.

Yerel kart durumunun ötesinde köprü, etkin kulaklık hakkında bildiği her şeyi MiLink'in
genişletilebilir hizmet-özellikleri paketine (`dev.hyperqcy.hyperos.info.schema` şema anahtarı)
yayımlar: cihaz ve bağdaştırıcı adları, model kimliği, biçim faktörü, genel ve bileşen başına pil
ile şarj bayrağı, geçerli ve desteklenen gürültü modları, taşıyıcı türleri, yetenekler ve bağlantı
bayrakları. Stok kart bilmediği anahtarları yok sayar; paketi okuyan bir ana bilgisayar — ya da
gelecekteki bir model kartı bağdaştırıcısı — ek kulaklık API'si kancası olmadan tam anlık görüntüyü
alır.

Eşleştirme ekranı, arama alanı olmadan eşleşmiş ve yakındaki kulaklıkları listeler. **Hakkında**
uygulamanın kendi sayfasıdır — görünüm (arayüz stili ve dil), sürüm, lisans, modül durumu, ada
önizlemesi, kart hedefi, katkıda bulunanlar ve yasal uyarı — **Cihaz bilgileri** ise bağlı
kulaklığın adını, adresini, kulak başına yazılımını ve taşıyıcısını listeler.

## Katkıda bulunanlar

- **[Miuix](https://github.com/yukonga/miuix)** — HyperOS tarzı Compose bileşenleri (Apache-2.0)
- **[ZeroUI](https://github.com/yukonga/ZeroUI)** — tasarım sistemi cephesinin kullandığı Miuix ve
  Material 3 bileşen kiti (Apache-2.0)
- **HyperEars** — bu projenin `hyperos/` modülünün uyarlandığı GPL-3.0 sistem köprüsü temeli
- **OpenQCY Desktop** — protokol araştırması (MIT)

Köprünün kaynağı GPL-3.0 HyperEars projesinden uyarlandı; geçerli lisans için `hyperos/` ve
`LICENSE` dosyalarına bakın.

Protokol için birim testleri:

```sh
./gradlew :core:protocol:testDebugUnitTest
```

## Yasal uyarı

HyperQCY, QCY ile bağlantılı değildir, QCY tarafından onaylanmamıştır veya desteklenmemektedir.
"QCY" ve ürün adları ilgili sahiplerinin ticari markalarıdır. Kullanım riski size aittir.

## Lisans

GPL-3.0. Bkz. [LICENSE](LICENSE).
