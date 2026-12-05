package com.weblab.rplace.weblab.rplace.business.constants;


import com.weblab.rplace.weblab.rplace.entities.Pixel;
import com.weblab.rplace.weblab.rplace.entities.dtos.TokenExtendResponseDto;

public class Messages {


    public static String colorMustBeCorrect = "Lütfen geçerli bir renk giriniz!";
    public static String pixelColorChanged = "Piksel rengi değiştirildi!";
    public static String pixelSuccessfullyAddedToDatabase = "Piksel veritabanında oluşturuldu!";
    public static String pixelSuccessfullyBrought = "Piksel başarıyla getirildi!";
    public static String boardSuccessfullyBrought = "Tablo başarıyla getirildi!";
    public static String pixelLogAdded = "Piksel kaydı eklendi!";
    public static String pixelLogsListed = "Piksel kayıtları listelendi!";
    public static String getPixelsUnsuccessful = "Piksel kayıtları getirilemedi!";
    public static String colorsMatrisSuccessfullyBrought = "Renk matrisi başarıyla getirildi!";
    public static String  noPixelsFound = "Hiçbir piksel kaydı bulunamadı!";
    public static String fillSuccessfullyExecuted = "Doldurma işlemi başarıyla gerçekleştirildi!";
    public static String fillAreaMustBeCorrect = "Başlangıç koordinatları bitiş koordinatlarından küçük olmalıdır!";
    public static String pixelLogsAdded = "Piksel kayıtları eklendi!";
    public static String emailSent = "E-posta başarıyla gönderildi!";
    public static String  emailNotSent = "E-posta şu an gönderilemedi. Lütfen birkaç dakika sonra yeniden deneyin.";
    public static String userDoesNotExist = "Bu kullanıcı mevcut değil!";
    public static String userSuccessfullyAdded = "Kullanıcı başarıyla eklendi!";
    public static String registrationSuccessful = "Giriş bağlantısı gönderildi! Lütfen spam ve gereksiz kutuları dahil gelen kutunuzu kontrol ediniz!";
    public static String invalidSchoolMail = "Kayıt başarısız! Lütfen @std.yildiz.edu.tr ile biten okul mailinizi giriniz!";
    public static String tokenNotFound = "Token bulunamadı!";
    public static String tokenFound = "Token bulundu!";
    public static String tokenAdded = "Token eklendi!";
    public static String tokenListed = "Tokenlar listelendi!";
    public static String userFound = "Kullanıcı bulundu!";
    public static String loginSuccess = "Giriş başarılı!";
    public static String loginFailed = "Giriş başarısız!";
    public static String loginLinkInvalid = "Giriş bağlantısı geçersiz, daha önce kullanılmış ya da süresi dolmuş! Lütfen yeni bir bağlantı isteyiniz!";
    public static String mailLoginClosed = "Mail ile giriş kapalı! Lütfen e-skylab ile giriş yapınız!";
    public static String eskylabLoginNotConfigured = "e-skylab ile giriş bu sunucuda henüz yapılandırılmadı!";
    public static String userNotFound = "Kullanıcı bulunamadı!";
    public static String lastPlacedTimeMustBeCorrect = "Piksel eklemek için son eklenen zamanı bekleyin!";
    public static String maxTokenCountReachedByIp = "Bu ağdan son 1 saatte çok fazla giriş bağlantısı istendi! Lütfen 1 saat sonra tekrar deneyin!";
    public static String maxTokenCountReachedByUser = "Bu adrese 1 saat içinde en çok 5 giriş bağlantısı gönderilebilir! Lütfen 1 saat sonra tekrar deneyin!";
    public static String bannedIpsNotFound = "Yasaklı IP'ler bulunamadı!";
    public static String bannedIpsFound = "Yasaklı IP'ler getirildi!";
    public static String bannedUsersNotFound = "Yasaklı kullanıcılar bulunamadı!";
    public static String bannedUsersFound = "Yasaklı kullanıcılar getirildi!";
    public static String userBanSuccess = "Kullanıcı başarıyla yasaklandı!";
    public static String ipBanSuccess = "IP başarıyla yasaklandı!";
    public static String ipBanned = "Bu IP adresi yasaklı!";
    public static String ipNotBanned = "Bu IP adresi yasaklı değil!";
    public static String userIsBanned = "Bu kullanıcı yasaklı!";
    public static String ipAlreadyBanned = "Bu IP adresi zaten yasaklı!";
    public static String userAlreadyBanned = "Bu kullanıcı zaten yasaklı!";
    public static String userNotBanned = "Bu kullanıcı yasaklı değil!";
    public static String userUnbanSuccess = "Kullanıcının yasağı kaldırıldı!";
    public static String ipUnbanSuccess = "IP adresinin yasağı kaldırıldı!";
    public static String cannotBanYourself = "Kendinizi yasaklayamazsınız!";
    public static String auditLogListed = "Moderasyon kayıtları listelendi!";
    public static String whitelistedMailsListed = "Whitelist kayıtları listelendi!";
    public static String whitelistedMailRevoked = "Whitelist kaydı iptal edildi!";
    public static String whitelistedMailRestored = "Whitelist kaydı geri yüklendi!";
    public static String whitelistedMailRestoreConflict = "Bu adresle etkin bir whitelist kaydı zaten var!";
    public static String whitelistLifecycleInvalid = "Geçersiz liste filtresi! current, revoked ya da all olmalı.";
    public static String logoutSuccess = "Çıkış başarılı!";
    public static String sessionEnded = "Oturumunuzun süresi doldu! Lütfen yeniden giriş yapınız!";
    public static String whitelistedMailExists = "Bu mail whitelisted!";
    public static String whitelistedMailDoesNotExist = "Bu mail whitelisted değil!";
    public static String pixelMustBeInsideCanvas = "Piksel tablo sınırları dışında olamaz!";
    public static String bringBackPreviousPixelsSuccessfullyExecuted = "Önceki pikseller başarıyla geri getirildi!";
    public static String invalidSchoolMailToAddPixel = "Piksel eklemek için okul maili ile giriş zorunludur!";
    public static String finalPixelColorsRetrieved = "Final piksel renkleri getirildi!";
    public static String finalPixelNotFound = "Final piksel bulunamadı!";
    public static String finalPixelRetrieved = "Final piksel getirildi!";
<<<<<<< HEAD
    public static String finalPixelsReplaced = "Final resim yüklendi!";
    public static String finalPixelsInvalid = "Final resim yüklenmedi:";
=======
>>>>>>> origin/main
    public static String pixelNotFound = "Piksel bulunamadı!";
    public static String tokenUsed = "Token kullanıldı!";
    public static String unixTimeListed = "Unix zamanları listelendi!";
    public static String invalidOrExpiredRequest = "Başarısız istek!";
    public static String turnstileVerificationFailed = "Turnstile doğrulaması başarısız oldu!";
    public static String tokenInvalid= "Token geçersiz!";
    public static String tokenExtended = "Token süresi uzatıldı!";
    public static String tokenExpired = "Token süresi doldu!";
    public static String tokenInvalidOrNotMatched = "Token geçersiz veya eşleşmiyor!";
    public static String tooManyRequests = "Çok fazla istek!";
    public static String otherOrigin = "Bu istek yalnız Place'in kendi sayfasından yapılabilir.";
}
