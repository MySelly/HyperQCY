# HyperQCY

[English](README.md) · **Türkçe**

[![CI](https://github.com/MySelly/HyperQCY/actions/workflows/ci.yml/badge.svg)](https://github.com/MySelly/HyperQCY/actions/workflows/ci.yml)

QCY kulaklıkları denetlemek için resmî olmayan, yalnızca Kotlin ile yazılmış bir Android
uygulaması. Kulaklığın Bluetooth LE protokolüyle doğrudan konuşur — QCY hesabı yok, analitik
yok, reklam yok.

> **Durum: kulaklık protokolü açısından özellik olarak eksiksiz, cihaz üzerinde doğrulama
> sınırlı.** Resmî QCY 4.0.7 uygulamasının belgelenmiş bir komutla gönderdiği her denetim A001
> için uygulanmıştır; JieLi RCSP yolu da açığa çıkardığı ayarları kapsar. Bir satır ancak
> bağlı kulaklık ilgili ayarı bildirdiğinde görünür. Özellikle JieLi yolu hâlâ gerçek donanımda
> doğrulanmayı bekliyor.

## Kapsam

HyperQCY yalnızca kulaklık kontrollerini içerir: yardımcı servis, sistem kancası veya hesap yoktur.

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

Kasıtlı olarak **yok**: mağaza/hesap hizmetleri ya da kulaklık kontrolleri yerine tescilli
aktarımlar oldukları için QCY mağazası, hesap ve giriş, topluluk/sosyal özellikler, yazılım
güncellemesi, sesli uyarı paketi indirme, yerel müzik yükleme (kapalı bir SPP protokolü üzerinden
tescilli `.bin`) ve yalnızca QCY'nin sunucu tarafı kontrol panelinde bulunan ayarlar. Kulaklığa
ulaşan panel tanımlı seçiciler (uzamsal ses modu, oynatma modu) uygulamada etiket tablosu
olmadığından ham cihaz değerleriyle sunulur.

Topluluk: Geliştiricinin Telegram hesabı <https://t.me/mysellysenpai> ve yardım sohbeti
<https://t.me/mysellyschat>. İkisi de **Hakkında → Topluluk** bölümünden bağlantılıdır.

Hedef cihazlar: **QCY T13 ANC**, **QCY H3 ANC** ve **QCY H3S**. T13 ANC ve H3S, JieLi RCSP
(servis `A002`) üzerinden sürülür; aynı A001 GATT servisini açığa çıkaran diğer QCY modelleri de
büyük olasılıkla çalışır.

## Tasarım

```
app                 Compose arayüzü ve ekran durumu; protokol veya GATT kodu içermez
ui/designsystem     tasarım sistemi cephesi ve çeviriler; UI kitini bilen tek modül
core/protocol       saf Kotlin çerçeveleme, komutlar ve modeller; birim testleriyle
core/bluetooth      tarama, GATT bağlantısı ve üst düzey cihaz oturumu
```

Ekranlar bir bileşen ailesine doğrudan bağlanmak yerine küçük bir tasarım sistemi cephesi
(`ui/designsystem`) kullanır. Cephe [ZeroUI](https://github.com/yukonga/ZeroUI) kitine yönlendirir;
kit ya Miuix (HyperOS tarzı) ya da Material 3 çizer; **Görünüm** çalışma anında ikisi arasında
geçiş yapar. Aynı sayfa görünümün geri kalanını da taşır: sistem/açık/koyu, saf siyah, vurgu rengi
ve palet, cam malzeme, arayüz ölçeği, liste yoğunluğu, başlık çubuğu, köşe biçimi, esnek kaydırma,
iletişim kutusu konumu, hareket, dokunsal geri bildirim ve ekran yenileme hızı. Her seçim hatırlanır
ve **Görünümü paylaş** bunları başka bir kurulumun yapıştırabileceği bir kod olarak kopyalar. İki
aile de aynı kittan yayımlandığı için ekranlar iki bileşen API'sinden de bağımsız kalır.

Arayüz metinleri İngilizce kaynak metinleriyle anahtarlanır ve cephede çevrilir; çevrilmemiş bir
metin basitçe İngilizceye döner. **Hakkında → Dil** Sistem, English ve Türkçe seçeneklerini sunar.

Cihaz seçicide arama alanı yoktur: liste kısadır ve reklamlar geldikçe yenilenir, bu yüzden
aranmasız da taranabilir kalır.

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

H3S paneli (2026-12-15'te yakalandı) bu model işleyişini genişletti: ANC sahneleri
Uyarlanabilir/Açık hava/İşe gidip gelme/Kapalı havada/Rüzgar önleyici olup `Kapalı havada` ve
`Açık hava`, H3'ün `Gürültülü` ve `Kapalı havada` için kullandığı kimliklerdedir; parametrik ön
ayarları 1–6 ile Uzamsal Ses (10), Yumuşak Dalış (15), Orijinal Ses Geliştirme (16) ve Saf Vokal
(17) aralığındadır ve bant başına filtre türü taşır; dengesi ise ADV özniteliği 12'de
(`0x32` = merkez) yaşar, komut 22 sessizdir. H3S ayrıca adını ancak bağlandıktan sonra bildirir
(ADV özniteliği 1), bu yüzden model tabloları tarama sonucuna değil bildirilen ada göre seçilir.
Komut 31, **Bağlantı kesildikten sonra kapanma** olarak sunulur (5/10/30/60 dakika veya kapalı).
## Derleme

Gereksinimler: JDK 21 ve API 37.2 kurulu bir Android SDK.

Bağımlılıklar yerel bir yayımlama adımı gerektirmeden çözülür: Miuix Maven Central'dan
(`top.yukonga.miuix.kmp`, 0.9.5-rc05) gelir; yayımlanmamış olan ZeroUI kiti ise `settings.gradle.kts`
tarafından okunan küçük bir Maven deposu olarak `libs/m2` altında barındırılır. CI de aynı
şekilde derler.

HyperQCY APK'sını derleyin:

```sh
./gradlew :app:assembleDebug
```

Düşük RAM'li bir makinede Gradle belleksiz kalıyorsa:

```sh
./gradlew :app:assembleDebug --max-workers=2 -Dorg.gradle.jvmargs=-Xmx2g
```

APK `app/build/outputs/apk/debug/app-debug.apk` konumuna yazılır.

Sürüm derlemeleri aynı kod yolunu kullanır ve R8'i kapalı tutar; bu, denetlenmelerini kolaylaştırır.
Kendi anahtarınızla imzalamak için depo kökünde (git tarafından yok sayılan) bir
`keystore.properties` oluşturun:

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

**Arka planda bağlı kalmak.** Kulaklık oturumu uygulama sürecinde yaşar ve Android arka plana
düşen bir süreci dakikalar içinde önbelleğe alıp öldürür — GATT bağlantısını ve gönderilen
düğme/ANC bildirimlerini de beraberinde götürür. Bu yüzden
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
yanıt çerçevelerini birebir kaydeder ve zaman damgalı bir metin raporunu MediaStore üzerinden
**İndirilenler/HyperQCY/** klasörüne yayımlar; rapora her dosya yöneticisinden, USB ile Windows'tan
veya sayfadaki Paylaş düğmesinden ulaşılabilir (eski sürümler `Android/data/dev.hyperqcy/files/`
altına yazıyordu; karşılaştırma için o raporlar yine okunur). Hiçbir yük göndermez, bu yüzden
sıfırlama ve kalibrasyon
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
açar (klasik uç nokta genellikle reddeder); ses bağlantıları, Android'in kurulmalarını beklediği
yer olan sistemin denetiminde kalır.

H3 düğme eşlemesi 43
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

Eşleştirme ekranı, arama alanı olmadan eşleşmiş ve yakındaki kulaklıkları listeler; dişli simgesi
**Görünüm** sayfasını açar (ana ekran ve Hakkında'dan da erişilir). **Hakkında** uygulamanın dili,
sürümü, lisansı, katkıda bulunanları ve yasal uyarısıyla ilgilenir; **Cihaz bilgileri** ise bağlı
kulaklığın adını, adresini, kulak başına yazılımını ve taşıyıcısını listeler.

## Katkıda bulunanlar

- **[Miuix](https://github.com/yukonga/miuix)** — HyperOS tarzı Compose bileşenleri (Apache-2.0)
- **[ZeroUI](https://github.com/yukonga/ZeroUI)** — tasarım sistemi cephesinin kullandığı Miuix ve
  Material 3 bileşen kiti (Apache-2.0)
- **OpenQCY Desktop** — protokol araştırması (MIT)
- **AutoEq** — düzeltme eğrisi verisi (MIT)

Protokol için birim testleri:

```sh
./gradlew :core:protocol:testDebugUnitTest
```

## Yasal uyarı

HyperQCY, QCY ile bağlantılı değildir, QCY tarafından onaylanmamıştır veya desteklenmemektedir.
"QCY" ve ürün adları ilgili sahiplerinin ticari markalarıdır. Kullanım riski size aittir.

## Lisans

GPL-3.0. Bkz. [LICENSE](LICENSE).
