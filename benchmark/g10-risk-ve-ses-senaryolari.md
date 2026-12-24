# G10: Risk ve ses davranışı senaryoları

Tarih: 28 Kasım 2026. Kullanıcı aşağıdaki altı beklenen davranışı onayladı.
Bu kontrol, sahte tespit, mesafe, saat ve ses bileşenleriyle JVM üzerinde
karar/anons mantığını sınar. Gerçek nesne doğruluğu, duyulan ses, TalkBack,
P95 ses gecikmesi ve yanlış güvenli karar oranı için cihaz/saha ölçümü gerekir.

| Senaryo | Beklenen karar ve anons | Otomatik kontrol |
|---|---|---|
| Belirsizlik bandında tespit | StopAndScan(LOW_CONFIDENCE); yön komutu yerine belirsizlik uyarısı | TemporalRiskAssessorTest.lowConfidenceDetection_isStopAndScan_neverClear |
| Tutarlı engelde güvenilir mesafe yok | StopAndScan(DEPTH_UNAVAILABLE); sayısal mesafe üretilmez | TemporalRiskAssessorTest.consistentObstacle_withoutDistance_isDepthUnavailable_notInventedDistance, noDepthMapAtAll_isDepthUnavailable |
| Kamera/algılama akışı kesiliyor veya kare eskiyor | StopAndScan(CAMERA_UNAVAILABLE/PIPELINE_STALLED); ilk kesinti devam eden konuşmayı ve bekleme aralığını aşar | PerceptionPipelineTest.sourceFailure_isCameraUnavailable, silentLiveCamera_triggersWatchdogWithoutAnotherFrame, staleFrame_isPipelineStalled_andSkipsInference; GuidanceAnnouncerTest.pipelineStall_interruptsOngoingSpeech |
| Aynı durma durumu sürüyor | Neden değişse de sürekli anons yok; üretim ayarlarında 15 saniye sonra hatırlatma | AnnouncementGateTest.persistentUncertainty_waits15SecondsDespiteReasonChanges; GuidanceAnnouncerTest.liveStopReminder_survivesReasonChangesAndSpeech |
| Toparlanma ardından aynı kesinti yeniden oluyor | Önceki kesintinin 15 saniyesini beklemeden yeni kesinti anons edilir | AnnouncementGateTest.sameInterruptionAfterRecovery_bypassesLongReminderInterval; GuidanceAnnouncerTest.recoveryDuringSpeech_allowsTheNextInterruption |
| Başka konuşma sırasında yeni kritik engel | Kısa STOP sesi önce istenir; TTS kritik öncelikle istenir, asgari bekleme aralığı aşılır | GuidanceAnnouncerTest.newCriticalObstacle_interruptsSpeechDuringLiveCooldown |

Test sınıfları `android/audio/src/test/kotlin/com/gormeasistani/audio/guidance/`
ve `android/perception/src/test/kotlin/com/gormeasistani/perception/` altındadır.
Üretim anons ayarları AppContainer içinde: uyarı tekrarı 6 saniye, asgari
anons aralığı 4 saniye, durma hatırlatması 15 saniye. Kritik engelin ilk
anonsuyla aynı kritik uyarının her karede yeniden seslendirilmesi farklıdır;
süren kritik uyarılar da tekrar filtresine tabidir.

## Güven eşiğinin sınırı

Mevcut risk mantığında belirsizlik eşiğine ulaşan fakat doğrulama eşiğinin
altında kalan tespit StopAndScan üretir. Belirsizlik eşiğinin de altındaki
çıktılar yok sayılır; ısınma penceresi dolu ve başka engel/kararsızlık yoksa
Clear oluşabilir (`veryLowConfidence_isIgnored`). Bu nedenle “düşük güven”
bütün model çıktılarının durma uyarısı ürettiği anlamına gelmez. Eşik altı
çıktılarda gerçek engel olup olmadığı etiketli sahnelerde ölçülmelidir.
Clear sessiz bir iç karardır, kullanıcıya yolun güvenli olduğu söylenmez.

## Doğrulama ve kalan işler

Android kökünde: `gradlew.bat :audio:testDebugUnitTest :perception:testDebugUnitTest`.
28 Kasım 2026'da komut `--rerun-tasks --console=plain` ile çalıştırıldı:
audio 34, perception 40 test; toplam 74 test geçti, hata ve atlanan test yok.
İki yeni ses regresyon testi eklendi; üretim kodu değiştirilmedi.

G10'un kapanması için ayrıca iki cihazda gerçek ses önceliği/tekrarı, Türkçe
mesafe ifadesi, TalkBack ve dokunma alanları kontrol edilmeli; etiketli
sahnelerde yanlış güvenli karar oranı ve kullanıcı gözlemleri raporlanmalıdır.

Push öncesi son yerel kontrolde aynı modül testleri yeniden doğrulandı:
audio 34, perception 43; toplam 77 test geçti, hata veya atlanan test yok.
Bitirme ve TÜBİTAK Debug Kotlin derlemeleri de başarılı. Bu kontrol cihaz
veya saha doğrulaması değildir.
