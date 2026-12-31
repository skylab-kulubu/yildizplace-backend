<div align="center">
  <a href="https://place.yildizskylab.com">
    <img src="https://raw.githubusercontent.com/skylab-kulubu/skylab-assets/main/logos/skylab/skylab-colored.svg" alt="SKY LAB Logosu" width="120" />
  </a>

  <h1>YıldızPlace API</h1>

  <p>
    SKY LAB'in ortak piksel tuvali YıldızPlace'in backend'i:<br />
    giriş, piksel, canlı tuval soketi, moderasyon ve saklama.
  </p>

  <p>
    <a href="https://place.yildizskylab.com"><img src="https://img.shields.io/badge/Canlı-place.yildizskylab.com-003694?style=for-the-badge" alt="Canlı" /></a>
    <img src="https://img.shields.io/badge/Java-21-ED8B00?style=flat-square&logo=openjdk&logoColor=white" alt="Java 21" />
    <img src="https://img.shields.io/badge/Spring_Boot-4.2.1-6DB33F?style=flat-square&logo=springboot&logoColor=white" alt="Spring Boot 4.2.1" />
    <img src="https://img.shields.io/badge/PostgreSQL-17-4169E1?style=flat-square&logo=postgresql&logoColor=white" alt="PostgreSQL 17" />
    <a href="https://github.com/skylab-kulubu/yildizplace-backend/pkgs/container/yildizplace-backend"><img src="https://img.shields.io/badge/GHCR-yildizplace--backend-2496ED?style=flat-square&logo=docker&logoColor=white" alt="GHCR imajı" /></a>
  </p>

  <p>
    <img src="https://place.yildizskylab.com/images/loading.gif" alt="YıldızPlace" width="160" />
    <img src="https://iili.io/dcTZdJe.png" alt="WEBLAB Logosu" width="160" />
  </p>
</div>

---

## Hızlı başlangıç

Hazır imaj GitHub Container Registry'dedir ve herkese açıktır (giriş yapmadan çekilir):

```sh
docker pull ghcr.io/skylab-kulubu/yildizplace-backend:production
```

| Etiket | Anlamı |
|---|---|
| `vX.Y.Z` | Bir yayın; değişmez (`main`'de bir kez derlenen imaja eklenir, yeniden derlenmez). İlk yayından sonra görünür |
| `vX.Y`, `vX`, `latest` | O dizideki son yayın / son kararlı yayın |
| `production` | Canlıda çalışan sürüm (`main`'de test edilmiş imajın aynısı, yeniden derlenmez) |
| `sandbox` | `main` dalının son hâli; canlıya henüz çıkmamış değişiklikleri de taşıyabilir |
| `sha-<7>` | Tek bir commit'in imajı (ör. `sha-2001daa`) |

İmaj iki platformludur (`linux/amd64`, `linux/arm64`). Sürümler SemVer'dir; her yayın bir `vX.Y.Z` GitHub Release'idir ve değişiklik notu oradadır ([ADR 0103](https://github.com/skylab-kulubu/e-skylab/blob/main/docs/adr/0103-products-are-versioned-with-semver-and-a-release-tags-the-image-built-once-on-main.md)). Uygulama yalnız Postgres ve bir SMTP sunucusu ister. Bu ikisini (Postgres 17, sahte SMTP olarak Mailpit) ve imajı birlikte açan örnek [`examples/docker-compose.yml`](examples/docker-compose.yml)'dadır:

```sh
POSTGRES_PASSWORD=yerel-bir-parola docker compose -f examples/docker-compose.yml up
```

- API: `http://localhost:8080`, giden mailler: `http://localhost:8025` (Mailpit).
- Başka bir etiket için: `PLACE_IMAGE_TAG=sandbox` (ya da bir `vX.Y.Z`).
- Şema açılışta Flyway ile kurulur; elle yapılacak bir göç adımı yoktur ([Veritabanı şeması](#veritabanı-şeması)).

Tek konteynerle, var olan bir Postgres ve SMTP sunucusuna karşı:

```sh
docker run --rm -p 8080:8080 \
  -e SPRING_DATASOURCE_URL=jdbc:postgresql://db.example:5432/yildizplace \
  -e SPRING_DATASOURCE_USERNAME=yildizplace \
  -e SPRING_DATASOURCE_PASSWORD \
  -e SPRING_MAIL_HOST=smtp.example.com \
  -e SPRING_MAIL_USERNAME=place@example.com \
  -e SPRING_MAIL_PASSWORD \
  -e TURNSTILE_SECRET_KEY \
  -e DOMAIN=example.com \
  -e PLACE_TRUSTED_PROXY_RANGES=127.0.0.1/32 \
  ghcr.io/skylab-kulubu/yildizplace-backend:production
```

(`-e AD` değeri kabuğun ortamından alır; sır komut satırına yazılmaz.)

### Zorunlu ortam değişkenleri

Biri eksikse uygulama açılmaz. Bütün liste: [Yapılandırma](#yapılandırma-ortam-değişkenleri).

| Değişken | Anlamı | Örnek |
|---|---|---|
| `SPRING_DATASOURCE_URL` | Postgres JDBC adresi | `jdbc:postgresql://db:5432/yildizplace` |
| `SPRING_DATASOURCE_USERNAME` | Veritabanı rolü | `yildizplace` |
| `SPRING_DATASOURCE_PASSWORD` | Veritabanı parolası (sır) | |
| `SPRING_MAIL_HOST` | SMTP sunucusu | `mail` |
| `SPRING_MAIL_USERNAME` | SMTP kullanıcısı; giriş mailleri bu adresten gider | `place@localhost` |
| `SPRING_MAIL_PASSWORD` | SMTP parolası (sır) | |
| `TURNSTILE_SECRET_KEY` | Cloudflare Turnstile gizli anahtarı (sır). Yerelde Cloudflare'in test anahtarı kullanılabilir | `1x0000000000000000000000000000000AA` |
| `DOMAIN` | Giriş çerezlerinin `Domain`'i | `localhost` |
| `PLACE_TRUSTED_PROXY_RANGES` | Önündeki ters vekilin CIDR aralıkları; `X-Forwarded-For` yalnız onlardan okunur. Varsayılanı yok | `127.0.0.1/32` (önünde vekil yoksa) |

### Ayakta mı?

`GET /health` oturum istemez ve veritabanını yoklar: iki saniye içinde yanıt gelirse `200` ve `{"status":"ok"}`, gelmezse `503` ve `{"status":"unavailable"}` döner (`Cache-Control: no-store`; nedeni yazmaz). Yoklamanın uygulama havuzundan ayrı, kendi tek bağlantısı vardır: havuz dolu diye uygulama sağlıksız sayılmaz. Aynı anda gelen istekler süren yoklamanın yanıtını paylaşır: veritabanına aynı anda tek sorgu gider. İmajın kendi sağlık denetimi (`HEALTHCHECK`) ve CI'ın imaj yoklaması bunu kullanır.

```sh
curl -fsS http://localhost:8080/health
```

### İlk giriş

- **Mail ile (varsayılan mod `mail`):** `POST /api/users/register` ve gövde `{"schoolMail":"ogrenci@std.yildiz.edu.tr"}`. Giriş bağlantısı Mailpit'te görünür. Bağlantı `PLACE_FRONTEND_URL` + `/play?token=…` biçimindedir (varsayılan `https://place.yildizskylab.com`); yerelde `token` değeri `POST /api/users/login` ucuna form alanı olarak verilir ya da frontend'in yerel sunucusunda `/play?token=…` açılır. `SCHOOL_MAIL_ENABLED=true` (varsayılan) iken yalnız `@std.yildiz.edu.tr` adresleri girer.
- **e-skylab ile:** Keycloak'ta `place` istemcisi ve sırrı (`KEYCLOAK_CLIENT_SECRET`) gerekir; yoksa uygulama açılır ama `/api/auth/eskylab/*` `503` döner. Admin ve moderatör yetkisi yalnız buradan gelir (Keycloak client rolleri `place:admin`, `place:moderator`). Ayrıntı: [e-skylab ile giriş](#e-skylab-ile-giriş-bff).

Bütün platformun (Keycloak dahil) birlikte kurulumu: [e-skylab](https://github.com/skylab-kulubu/e-skylab).

## YıldızPlace hakkında

YıldızPlace, SKY LAB: Yıldız Teknik Üniversitesi Bilgisayar Bilimleri Kulübü'nün web ekibi WEBLAB tarafından geliştirilen bir Reddit r/place klonudur: öğrenciler ortak bir tuvale belli aralıklarla birer piksel koyar, tuval herkese canlı yansır. Bu depo projenin backend kodlarını içerir.

YıldızPlace'e buradan erişebilirsiniz: [place.yildizskylab.com](https://place.yildizskylab.com)

## Proje geliştiricileri

[Yusuf Açmacı GitHub](https://github.com/yustyy)

[Yusuf Açmacı LinkedIn](https://www.linkedin.com/in/yusuf-acmaci)

[Egehan Avcu GitHub](https://github.com/egehanavcu)

[Egehan Avcu LinkedIn](https://www.linkedin.com/in/egehanavcu/)

## Platformdaki yeri

YıldızPlace bir etkinlik uygulamasıdır: SKY LAB platformuyla aynı sunucuda ama ayrı bir Dokploy projesinde çalışır, kendi veritabanını ve kendi sırlarını tutar ([ADR-0057](https://github.com/skylab-kulubu/e-skylab/blob/main/docs/adr/0057-event-apps-run-in-their-own-dokploy-project.md)). Platformdan kimlik için Keycloak'ı (realm `e-skylab`), `PLACE_MAIL_SENDER=skynotify` ise giriş maili için SkyNotify'ı kullanır; core ya da RabbitMQ ile konuşmaz.

| Ad | Ne |
|---|---|
| `place.yildizskylab.com` | Frontend (Next.js). Org içindeki [`yildizplace-frontend`](https://github.com/skylab-kulubu/yildizplace-frontend) şablon; çalışan arayüz şu an [`egehanavcu/rplace-frontend`](https://github.com/egehanavcu/rplace-frontend)'te |
| `place-api.yildizskylab.com` | Bu backend ([ADR-0090](https://github.com/skylab-kulubu/e-skylab/blob/main/docs/adr/0090-product-hostnames-are-english-proper-names-stay-old-names-are-deleted.md)). Eski adı `api.place.yildizskylab.com` taşıma dönemi boyunca durur |
| `e.yildizskylab.com` | Keycloak, realm `e-skylab`; Place'in istemcisi `place` |

```mermaid
flowchart LR
  B[Tarayıcı] -->|sayfa| FE[place.yildizskylab.com<br/>frontend]
  B -->|"/api/** (user_token çerezi)<br/>/rplace (SockJS + STOMP)"| API[place-api.yildizskylab.com<br/>bu depo]
  API -->|OIDC code + PKCE| KC[e.yildizskylab.com<br/>Keycloak, realm e-skylab]
  API --> PG[(PostgreSQL 17)]
  API -->|SMTP| MAIL[Mail sunucusu]
  API -.->|PLACE_MAIL_SENDER=skynotify| SN[SkyNotify]
  API -->|siteverify| TS[Cloudflare Turnstile]
```

Platformun genel mimarisi ve bütün depolar: [e-skylab](https://github.com/skylab-kulubu/e-skylab) ([mimari](https://github.com/skylab-kulubu/e-skylab/blob/main/docs/architecture.md), [depolar](https://github.com/skylab-kulubu/e-skylab/blob/main/docs/repositories.md)).

## Teknoloji

| Katman | Seçim |
|---|---|
| Dil | Java (kaynak seviyesi 17; imaj ve CI JDK 21, `eclipse-temurin:21-jre-alpine`) |
| Çatı | Spring Boot 4.2.1 (Web MVC, WebSocket, Data JPA, Security, Validation, Mail) |
| Veritabanı | PostgreSQL 17 (compose, CI ve testler); şema Flyway göçleriyle |
| Canlı tuval | Spring WebSocket, SockJS üzerinden STOMP, basit broker (`/topic`) |
| OIDC istemcisi | Nimbus `oauth2-oidc-sdk` 11.39.1 |
| Gözlemlenebilirlik | Micrometer (Prometheus), Micrometer Tracing + OpenTelemetry (OTLP), Spring Boot yapılandırılmış log (JSON) |
| Bot koruması | Cloudflare Turnstile |
| Derleme | Maven (`mvnw` dahil), çok aşamalı Dockerfile (`maven:3.9.6-eclipse-temurin-21`) |
| Test | JUnit 6, Testcontainers 2.0.5 (Postgres 17, `mock-oauth2-server`), GreenMail 2.1.8 |

## Mimari

Katmanlı Spring yapısı (`com.weblab.rplace.weblab.rplace`):

```
src/main/java/com/weblab/rplace/weblab/rplace/
├── webAPI/
│   ├── controllers/        # HTTP uçları (/api/**)
│   └── webSocket/          # Tuval soketi /rplace (STOMP, yalnız sunucu yayını)
├── business/
│   ├── abstracts/          # Servis arayüzleri
│   ├── concretes/          # İş kuralları (piksel, giriş, yasak, whitelist, denetim kaydı)
│   └── constants/          # Kullanıcıya dönen mesajlar
├── dataAccess/abstracts/   # Spring Data JPA depoları
├── entities/               # JPA varlıkları ve dtos/
└── core/
    ├── configs/            # Güvenlik, CORS, giriş modu, bakım zamanlaması, saat
    ├── security/           # Oturum filtresi, çerezler, istemci adresi, e-skylab (OIDC) istemcisi
    ├── retention/          # Günlük imha işi (ADR-0062)
    └── utilities/          # Mail (SMTP ya da SkyNotify), Turnstile, Result tipleri
src/main/resources/
├── application.properties      # Sır olmayan varsayılanlar
└── application-dev.properties  # dev profili: localhost:3000 CORS
```

- Bağımlılık yönü: `webAPI` → `business` → `dataAccess` → `entities`; `core` her katmana yardımcıdır.
- Her uç `Result` / `DataResult` döner: `{"success": true|false, "message": "...", "data": ...}`. Her ret `success:false`, bir `code` ve ona uyan HTTP durumuyla gelir ([Hata kodları](#hata-kodları)).
- Oturum çerezle taşınır (`user_token`); `TokenAuthFilter` her istekte oturumu, yasakları ve yetkili oturumun süresini denetler.

## Ana kavramlar

- **Place hesabı:** okul adresiyle (`users.school_mail`) tanınır. Mail ile gelen de e-skylab ile gelen de aynı hesaba düşer; e-skylab'dan gelen adres yalnız `school_email` claim'inden okunur (School e-mail, [ADR-0060](https://github.com/skylab-kulubu/e-skylab/blob/main/docs/adr/0060-place-login-mode-is-configurable-and-roles-come-from-keycloak.md)). Kulüp üyesi (Member) olmak gerekmez.
- **Oturum:** `user_tokens` satırı; tarayıcıda yalnız `user_token` çerezi. Kaynağı `MAIL` ya da `ESKYLAB`.
- **Yetkili oturum:** Keycloak'tan `place:admin` ya da `place:moderator` client rolüyle açılan, `PLACE_ELEVATED_SESSION_TTL` sonra biten e-skylab oturumu.
- **Piksel:** tuvaldeki (`pixels`, varsayılan 400×400) bir hücre; her koyuş `pixel_logs`'a yazılır.
- **Yasak:** kullanıcı (`banned_users`) ya da adres (`banned_ips`) yasağı; her değişiklik `moderation_audit_log`'a yazılır.
- **Whitelist:** `whitelisted_mails`; silinmez, iptal edilir ve geri yüklenir ([ADR-0042](https://github.com/skylab-kulubu/e-skylab/blob/main/docs/adr/0042-durable-domain-records-are-archived-not-deleted.md)).
- **Periyodik imha koşusu (Periodic destruction run):** günlük imha işi ve kişisiz makbuzu ([ADR-0062](https://github.com/skylab-kulubu/e-skylab/blob/main/docs/adr/0062-retention-periods-and-periodic-destruction.md)).

## API

Bütün uçlar `/api/` altındadır (platformun `/v1` düzenine geçmedi); servis hesabıyla çağrılan bir uç yoktur. API tanımı (OpenAPI 3) denetleyicilerden üretilir ve herkese açıktır: `GET /v3/api-docs` (springdoc; Swagger arayüzü yok). Platformun ortak API belge sayfası (Scalar, `api.yildizskylab.com` kökünde) belgeleri derleme anında üretip aynı kökenden sunar; Place'in belgesi çalışma anında üretilir ve `/v3/api-docs` için CORS yoktur. Sayfaya alınması ayrı iş: belge derlemede dosyaya yazılır ya da sayfa onu sunucu tarafında çeker.

Erişim `SecurityConfig`'tedir. "Herkese açık" oturum istemez; "kullanıcı" her oturumdur; "mod" `ROLE_MODERATOR` ya da `ROLE_ADMIN` ister; "admin" yalnız `ROLE_ADMIN`.

| Uç | Erişim | Ne |
|---|---|---|
| `GET /health` | herkese açık | Sağlık: veritabanı yoklaması, `200`/`503` ([Ayakta mı?](#ayakta-mı)) |
| `GET /v3/api-docs` | herkese açık | API tanımı (OpenAPI 3) |
| `GET /api/auth/mode` | herkese açık | Giriş modu: `{"mode":"mail","adminLogin":"eskylab"}` |
| `GET /api/auth/session` | herkese açık | Bu tarayıcının oturumu: `{"loggedIn":false}` ya da `loggedIn`, `schoolMail`, `source` (`mail`/`eskylab`), `role` (`user`/`moderator`/`admin`), `endsAt` (yalnız yetkili oturumda) |
| `POST /api/users/register` | herkese açık | Mail girişi: bağlantı iste (`{"schoolMail":"..."}`) |
| `POST /api/users/login` | herkese açık | Mail girişi: bağlantıyı aç (form alanı `token`) |
| `GET /api/users/logout` | herkese açık | Eski çıkış (`Deprecation: true`): yalnız Place oturumunu kapatır. Yerine `POST /api/auth/eskylab/logout` |
| `GET /api/auth/eskylab/login` | herkese açık | Keycloak'a yönlendirir (`prompt=none`, `returnTo`) |
| `GET /api/auth/eskylab/callback` | herkese açık | Keycloak dönüşü |
| `POST /api/auth/eskylab/logout` | izinli köken | Place ve e-skylab oturumunu kapatır |
| `GET /api/pixels/getColors` | herkese açık | İzinli renkler |
| `GET /api/pixels/getPixelsBetweenDates` | herkese açık | Aralıkta değişen hücreler (geri getirilenler dahil), şimdiki renkleriyle; her hücre bir kez. 24 saatten uzun aralıkta kayıtlara bakılmaz, tuvalin bütün hücreleri döner: kopup dönen istemci için sonuç aynıdır, yanıt hiçbir aralıkta tuvalden büyük olmaz |
| `GET /api/pixels/getUnixTime` | herkese açık | Sunucu saati |
| `POST /api/userTokens/extendToken` | kullanıcı | Turnstile doğrulamasıyla 90 saniyelik piksel penceresi açar |
| `POST /api/pixels/addProtectedPixel` | kullanıcı | Piksel koy (açık pencere, kişi başı 3 saniyede bir, veritabanında denetlenir: aynı anda gelen iki istekten yalnız biri geçer; reddedilen piksel beklemeyi başlatmaz; yetkili oturum beklemez) |
| `POST /api/pixels/addPixel` | mod | Doğrudan piksel (bekleme yok) |
| `POST /api/pixels/fill`, `bringBackPixels` | admin | Alan doldurma, alanı önceki hâline getirme (tuval geneli) |
| `PUT /api/finalPixels` | admin | Final resmi yükle (bütün liste, eskisinin yerine; aşağıda "Final resim") |
| `GET /api/finalPixels/summary` | mod | Final resim kipi açık mı, kaç hücre, tuvalde kaç hücre |
| `GET /api/pixels/getBoard`, `getByXAndY` | mod | Tuval ve tek piksel |
| `GET /api/pixelLogs/**` | mod | Piksel kayıtları (piksel, adres, okul adresi, koordinat, tarih aralığına göre) |
| `GET /api/userTokens/getAll`, `getUserToken` | mod | Oturum kayıtları (özet ve Turnstile cevabı gösterilmez) |
| `/api/bans/**` | mod | Yasaklar ve denetim kaydı ([Yasaklar](#yasaklar)) |
| `/api/whitelistedMails/**` | mod | Whitelist yaşam döngüsü ([Whitelist](#whitelist)) |

## Olaylar

RabbitMQ ya da başka bir mesaj kuyruğu yoktur. Tek olay kanalı tuval soketidir:

- Uç: `/rplace` (SockJS üzerinden STOMP), yalnız izinli kökenlerden.
- Sunucu yayınları: `/topic/pixels` (kabul edilen her piksel) ve `/topic/fill` (tek renkli alan: doldurma; geri getirmede gerçekten değişen hücreler, eski renkleriyle ve olabildiğince büyük parçalarla). İstemci yalnız abone olur; gönderdiği her `SEND` reddedilir (aşağıda "Oturum değerleri ve çerezler").

## Yerel geliştirme

### Gereksinimler

- JDK 21 (imaj ve CI de JDK 21 kullanır)
- Maven (ya da depodaki `./mvnw`)
- PostgreSQL 17
- Docker (testler Testcontainers ile gerçek bir Postgres açar; yerel çalıştırma için de kullanılır)

### Kaynaktan çalıştırma (Docker Compose)

```sh
docker compose up --build
```

Kökteki `docker-compose.yml` imajı kaynaktan derler; Postgres 17, sahte bir SMTP sunucusu (Mailpit) ve uygulama açılır. API `http://localhost:8080`, giden mailler `http://localhost:8025` adresinde görünür. Compose dosyasındaki değerler yalnız yerel geliştirme içindir. Hazır imajla çalıştırmak için: [Hızlı başlangıç](#hızlı-başlangıç).

Frontend'in yerel sunucusu (`http://localhost:3000`) için `SPRING_PROFILES_ACTIVE=dev` verin (CORS ve tuval soketi).

### Yapılandırma: ortam değişkenleri

Bütün yapılandırma ortam değişkenlerinden okunur (Spring'in ortam değişkeni eşlemesi: `spring.mail.host` ← `SPRING_MAIL_HOST`, `domain` ← `DOMAIN`). `application.properties` yalnız sır olmayan varsayılanları tutar; repoya sır ya da sunucuya özgü değer yazılmaz. Zorunlu bir değişken eksikse uygulama açılmaz.

| Değişken | Zorunlu | Varsayılan | Açıklama |
|---|---|---|---|
| `SPRING_DATASOURCE_URL` | evet | | `jdbc:postgresql://<sunucu>:5432/<veritabanı>` |
| `SPRING_DATASOURCE_USERNAME` | evet | | Veritabanı rolü |
| `SPRING_DATASOURCE_PASSWORD` | evet (sır) | | Veritabanı parolası |
| `PLACE_MAIL_SENDER` | hayır | `smtp` | Giriş mailini kim gönderir: `smtp` ya da `skynotify` ([Giriş mailini gönderen](#giriş-mailini-gönderen)). Başka bir değerde uygulama açılmaz |
| `SKYNOTIFY_URL` | `skynotify` ise | | SkyNotify'ın adresi, `/v1` olmadan (`https://api.yildizskylab.com/api/skynotify`) |
| `KEYCLOAK_SERVICE_CLIENT_ID` | hayır | `place-service` | Place'in SkyNotify'ı çağırdığı servis hesabının Keycloak istemcisi; giriş istemcisi `place` değildir |
| `KEYCLOAK_SERVICE_CLIENT_SECRET` | `skynotify` ise (sır) | | O istemcinin sırrı. Dokploy'da yalnız OpenBao referansı |
| `SPRING_MAIL_HOST` | `smtp` ise | | SMTP sunucusu |
| `SPRING_MAIL_USERNAME` | `smtp` ise | | SMTP kullanıcısı; giriş mailleri bu adresten gönderilir |
| `SPRING_MAIL_PASSWORD` | `smtp` ise (sır) | | SMTP parolası |
| `SPRING_MAIL_PORT` | hayır | `587` | SMTP portu |
| `SPRING_MAIL_PROPERTIES_MAIL_SMTP_AUTH` | hayır | `true` | SMTP kimlik doğrulaması |
| `SPRING_MAIL_PROPERTIES_MAIL_SMTP_STARTTLS_ENABLE` | hayır | `true` | STARTTLS. 465 portunda doğrudan TLS için `SPRING_MAIL_PROPERTIES_MAIL_SMTP_SSL_ENABLE=true` |
| `MANAGEMENT_SERVER_PORT` | hayır | `8081` | Metriklerin portu (`/actuator/prometheus`, aşağıda "Metrikler"). Traefik'e verilmez; API portundan (`SERVER_PORT`) farklı olmalı |
| `TURNSTILE_SECRET_KEY` | evet (sır) | | Cloudflare Turnstile gizli anahtarı (`/api/userTokens/extendToken`) |
| `DOMAIN` | evet | | Giriş çerezlerinin (`user_token`, `isAdmin`) `Domain` değeri. Frontend'in adını ve bu backend'in adını birlikte kapsamalı (production: `yildizskylab.com`; frontend `place.`, backend `place-api.`) |
| `PLACE_TRUSTED_PROXY_RANGES` | evet | | Önündeki ters vekilin (Traefik) virgülle ayrılmış CIDR aralıkları ya da tek adresleri. `X-Forwarded-For` yalnız bağlantı bunlardan birinden geliyorsa okunur (aşağıya bakın). Varsayılanı yoktur: her kurulum kendi vekil ağını yazar (production değeri deponun dışında, Dokploy env'inde durur; buraya iç adres yazılmaz). Tanımsız ya da boşsa uygulama adını söyleyerek açılmaz; aralık ya da adres olmayan bir değerde de açılmaz. Yerel compose dosyaları loopback verir |
| `PLACE_LEGACY_COOKIE_DOMAIN` | hayır | | Yalnız API başka bir ada taşınırken ([ADR 0090](https://github.com/skylab-kulubu/e-skylab/blob/main/docs/adr/0090-product-hostnames-are-english-proper-names-stay-old-names-are-deleted.md)): çerezlerin önceki `Domain`'i (`place.yildizskylab.com`). Bu adın altındaki bir ada canlı oturumla gelen istek çerezlerini `DOMAIN`'de (kalan süresiyle) yeniden alır, eskileri silinir; oradaki çıkış ikisini de siler. Boş: kapalı. `DOMAIN`'in alt alanı olmalı, yoksa uygulama açılmaz (aşağıya bakın) |
| `PLACE_LOGIN_MODE` | hayır | `mail` | Giriş yöntemi: `mail`, `eskylab` ya da `both` (aşağıya bakın). Başka bir değerde uygulama açılmaz |
| `PLACE_LOGIN_LINK_TTL` | hayır | `1h` | Mailden gelen giriş bağlantısının geçerlilik süresi (`30m`, `1h` gibi) |
| `PLACE_LOGIN_LINK_SINGLE_USE` | hayır | `false` | `true`: bağlantı yalnız bir kez giriş yapar. `false`: süresi dolana kadar yeniden giriş yapar (aşağıya bakın) |
| `PLACE_LOGIN_LINKS_PER_IP_PER_HOUR` | hayır | `1000` | Bir ağdan (tek dış adres) saatte istenebilecek en çok giriş bağlantısı. Kampüs ağı dışarıya tek adresle çıkabilir: etkinlikteki herkes bu sayıya birlikte girer. Kişiyi asıl sınırlayan, adres başına saatte 5 bağlantıdır; o sabittir. Pozitif tam sayı değilse uygulama açılmaz |
| `PLACE_LOGIN_LINKS_PER_TEN_MINUTES` | hayır | `200` | Herkese birlikte 10 dakikada gönderilebilecek en çok giriş bağlantısı. Mailler, platformun giriş kodlarının da çıktığı kutudan gider; bu sınır onların gecikmesini önler. 10 dakikada bundan çok kişinin gireceği bir etkinlikten önce yükseltin. Pozitif tam sayı değilse uygulama açılmaz |
| `PLACE_LOGIN_LINKS_PER_DAY` | hayır | `3000` | Aynı sınırın son 24 saat için olanı. Pozitif tam sayı değilse uygulama açılmaz |
| `PLACE_MAINTENANCE_ENABLED` | hayır | `true` | 15 dakikada bir bakım: süresi geçmiş yetkili oturumları ve dönülmemiş e-skylab girişlerini siler, düz kalmış giriş değerlerini özetler (aşağıya bakın) |
| `PLACE_ELEVATED_SESSION_TTL` | hayır | `8h` | Admin ya da moderatör yetkili oturumun ömrü (`30m`, `8h` gibi); sonra oturum biter ve yeni girişte roller Keycloak'tan yeniden okunur (aşağıya bakın) |
| `RETENTION_SWEEP_MODE` | hayır | `dry-run` | Günlük imha işi: `off`, `dry-run` (yalnız sayar) ya da `apply` (siler/boşaltır). Başka bir değerde uygulama açılmaz (aşağıya bakın) |
| `EVENT_ENDED_AT` | hayır | | Bir etkinliğin bitişi: `2025-05-18` (o günün sonu, Türkiye saati) ya da `2025-05-18T22:00:00+03:00`. Verilirse süreler bundan da sayılır (satırın zamanından geç olanı). Tarih olmayan değer loga yazılır; uygulama açılır, dry-run onsuz sayar, `apply` hiçbir şeyi değiştirmez (`config_error`) |
| `RETENTION_SWEEP_MAX_ROWS` | hayır | `50000` | Fren: bir kural bundan çok satır değiştirecekse o gün reddedilir |
| `RETENTION_SWEEP_BATCH_SIZE` | hayır | `500` | `apply`'da tek komutun değiştirdiği en çok satır |
| `KEYCLOAK_CLIENT_SECRET` | e-skylab girişi için (sır) | | Keycloak istemcisi `place`'in sırrı. Dokploy'da yalnız OpenBao referansı. Yoksa uygulama yine açılır, mail girişi çalışır, `/api/auth/eskylab/*` `503` döner |
| `KEYCLOAK_ISSUER` | hayır | `https://e.yildizskylab.com/realms/e-skylab` | e-skylab realm'inin issuer'ı; uç noktalar buradaki `.well-known/openid-configuration`'dan okunur |
| `KEYCLOAK_CLIENT_ID` | hayır | `place` | Keycloak istemcisi |
| `KEYCLOAK_REDIRECT_URI` | hayır | `https://api.place.yildizskylab.com/api/auth/eskylab/callback` | Bu backend'in dönüş adresi; Keycloak'taki istemcide birebir aynısı kayıtlı olmalı. Production'da açıkça `https://place-api.yildizskylab.com/api/auth/eskylab/callback` ([ADR 0090](https://github.com/skylab-kulubu/e-skylab/blob/main/docs/adr/0090-product-hostnames-are-english-proper-names-stay-old-names-are-deleted.md)); varsayılan eski ad silinince değişir |
| `PLACE_FRONTEND_URL` | hayır | `https://place.yildizskylab.com` | e-skylab girişinin bittiği frontend; maildeki giriş bağlantısı da buraya gider (`<frontend>/play?token=...`). Boşsa bağlantı production frontend'ine gider |
| `PLACE_CORS_ALLOWED_ORIGINS` | hayır | `https://place.yildizskylab.com` | Tarayıcıdan `/api/**`'yi giriş çerezleriyle çağırabilen ve tuval soketini (`/rplace`) açabilen kökenler, virgülle ayrılmış. `dev` profili `http://localhost:3000`'i ekler (aşağıya bakın) |
| `SPRING_DATASOURCE_HIKARI_MAXIMUM_POOL_SIZE` | hayır | `10` | Bir kopyanın istekler için açtığı en çok veritabanı bağlantısı; `GET /health` bir bağlantı daha tutar. Dağıtımda eski ve yeni kopya kısa süre birlikte koşar: Postgres'in `max_connections`'ında iki katı sayılır |
| `SERVER_PORT` | hayır | `8080` | HTTP portu |
| `CANVAS_MAX_PIXEL_X` | hayır | `399` | Tuvalin en büyük x koordinatı (0'dan başlar) |
| `CANVAS_MAX_PIXEL_Y` | hayır | `399` | Tuvalin en büyük y koordinatı |
| `SCHOOL_MAIL_ENABLED` | hayır | `true` | Yalnız `@std.yildiz.edu.tr` adresleri giriş yapıp piksel koyabilir |
| `FINAL_PIXEL_ENABLED` | hayır | `false` | Final resim kipi: konan her piksel hücrenin final rengini alır (aşağıda "Final resim") |
| `SPRING_PROFILES_ACTIVE` | hayır | | `dev`: `http://localhost:3000` kökenini ekler (`application-dev.properties`). Production'da verilmez. `dev`'de loglar JSON değil, düz satırdır |
| `OTEL_SERVICE_NAME` | hayır | `place` | Her JSON log satırının `service` alanı ve izlerin `service.name`'i (aşağıda "Loglar ve izler"). Production: `place` |
| `OTEL_EXPORTER_OTLP_ENDPOINT` | hayır | | İzlerin OTLP/HTTP ile gönderildiği collector (`http://otel-collector:4318`; `/v1/traces` eklenir). Tanımsız ya da boşsa dışa aktarıcı hiç kurulmaz, hiçbir yere bağlanılmaz; `traceparent` ve loglardaki `trace_id` yine çalışır |
| `OTEL_EXPORTER_OTLP_TRACES_ENDPOINT` | hayır | | Yalnız izlerin tam adresi (olduğu gibi kullanılır); verilirse `OTEL_EXPORTER_OTLP_ENDPOINT`'in önüne geçer |
| `OTEL_RESOURCE_ATTRIBUTES` | hayır | | İzlere eklenen nitelikler, `anahtar=değer` virgülle (`deployment.environment.name=production`). Servis adı için `OTEL_SERVICE_NAME` kullanılır (ikisi de varsa o geçer) |
| `OTEL_TRACES_SAMPLER` | hayır | `parentbased_always_on` | Örnekleme. Varsayılan: her iz tutulur, gelen `traceparent` örneklenmemiş diyorsa o istek de tutulmaz |

### Hata kodları

Her ret `{"success":false,"message":"...","code":"..."}` gövdesi ve koda uyan HTTP durumuyla gelir. İstemci `code`'a bakar; mesaj insan içindir ve değişebilir. Yayımlanmış bir kod değişmez. Giriş kodları [Giriş](#giriş) bölümünde; öbürleri:

| Durum | `code` |
|---|---|
| `400` | `color_invalid`, `pixel_outside_canvas`, `pixel_request_invalid` (hücre numarası eskimiş ya da bozuk), `turnstile_failed`, `turnstile_expired`, `turnstile_mismatch` (üçünde de Turnstile yeniden çözülür), `fill_area_invalid`, `final_pixels_invalid`, `cannot_ban_self`, `whitelist_lifecycle_invalid` |
| `401` | `session_not_found`, `session_ended` |
| `403` | `banned`, `school_mail_required`, `other_origin`, `cannot_ban_admin` (oturumu açık bir yöneticiyi yalnız başka bir yönetici yasaklar) |
| `404` | `user_not_found`, `token_not_found`, `pixel_not_found`, `final_pixel_not_found`, `whitelist_entry_not_found`, `user_not_banned` ve `ip_not_banned` (yasak kaldırırken) |
| `409` | `user_already_banned`, `ip_already_banned`, `whitelist_restore_conflict` |
| `429` | `pixel_cooldown` (iki piksel arasında 3 saniye) |
| `503` | `eskylab_login_not_configured` |

Bir soruya verilen "yok" cevabı hata değildir, `200` ve `success:false` ile gelir: `getPixelsBetweenDates`'te `no_pixels_found`, `isUserBanned` ve `isIpBanned`'da `user_not_banned` ve `ip_not_banned`.

Servise varmadan reddedilen ve beklenmedik hatayla biten isteklerin cevabı RFC 9457 (`application/problem+json`) biçimindedir ve aynı `success`, `message`, `code` alanlarını da taşır (`ApiErrors`): `request_malformed`, `param_missing` ve `param_invalid` (`param` alanın adıdır), `not_found`, `method_not_allowed`, `request_invalid`, `internal_error` (`500`; neden yalnız logdadır).

### Giriş mailini gönderen

`PLACE_MAIL_SENDER` giriş bağlantısını kimin gönderdiğini seçer. Giriş modundan (`PLACE_LOGIN_MODE`) ayrıdır.

- **`smtp` (varsayılan):** Place maili kendisi, SMTP kullanıcısı ve parolasıyla gönderir (`SPRING_MAIL_*`).
- **`skynotify`:** mail, platformun mail servisi SkyNotify'dan çıkar; Place'te mail parolası durmaz ve `SPRING_MAIL_*` gerekmez. Place, servis hesabının (`KEYCLOAK_SERVICE_CLIENT_ID`) kısa ömürlü token'ıyla `POST /v1/mail_tasks/single` ucunu çağırır. Metin SkyNotify'ın `account.place-login-link` şablonundadır; Place yalnız adresi ve bağlantıyı (`loginLink`) verir. Mail izlenmez; SkyNotify adresi ve bağlantıyı gönderince siler (`erase_after_send`).

`skynotify` için önce hazır olması gerekenler: Keycloak'ta `place-service` istemcisinin (yalnız servis hesabı) `skynotify:access` ve `skynotify:mails:send` rolleri, SkyNotify'da sistem şablonu `account.place-login-link`. Ayar eksikse uygulama eksik değişkeni söyleyerek açılmaz; kendiliğinden SMTP'ye dönmez.

- SkyNotify yanıt vermezse ya da `5xx` dönerse aynı istek bir kez daha, aynı `Idempotency-Key` ile gönderilir; ilk istek alınmışsa ikinci mail çıkmaz. Token reddedilirse (`401`) yenisi alınıp bir kez daha denenir. Başka bir ret (`403`: rol yok, `404`: şablon yok) yeniden denenmez.
- İkinci deneme de olmazsa kişi SMTP'deki yanıtın aynısını alır: `503`, `mail_not_sent`. SkyNotify maili kesin almadıysa (bağlantı kurulamadı, token alınamadı, `4xx`, `500`, `503`) bağlantı kaydı silinir, sınırlara sayılmaz. İki denemeden birinin yanıtı kaybolduysa (zaman aşımı, kopan bağlantı, vekilin `502`/`504` yanıtı) mail yine de gelebilir: kayıt kalır, gelen maildeki bağlantı çalışır ve sınırlara sayılır. Kişi yeniden isterse yeni bir bağlantı, yeni bir mail olur.
- Başarı, SkyNotify'ın maili kuyruğuna aldığı demektir; mail kısa süre sonra gider. Sonradan geri dönen mailden Place'in haberi olmaz.

### Giriş

Giriş yöntemi `PLACE_LOGIN_MODE` ile seçilir ([ADR 0060](https://github.com/skylab-kulubu/e-skylab/blob/main/docs/adr/0060-place-login-mode-is-configurable-and-roles-come-from-keycloak.md)): `mail` (varsayılan; okul mailine gelen bağlantı), `eskylab` ya da `both`. Değiştirmek için değişkeni değiştirip uygulamayı yeniden başlatmak yeter. e-skylab ile giriş her modda açıktır: admin ve moderatörler her modda onunla girer.

- `GET /api/auth/mode` (herkese açık) modu söyler: `{"mode":"mail","adminLogin":"eskylab"}`. `adminLogin` her modda `eskylab`'dır: admin ve moderatörler e-skylab ile girer. Frontend giriş sayfasını buna göre gösterir.
- Bağlantı isteme `POST /api/users/register` ve JSON gövde `{"schoolMail":"..."}`; bağlantıyı açma `POST /api/users/login` ve form alanı `token` (`application/x-www-form-urlencoded`). Adres ya da bağlantı sorgu dizesinde (`?schoolMail=`, `?token=`) erişim loglarında, tarayıcı geçmişinde ve `Referer`'da kalır. Canlı frontend hâlâ `GET ...?schoolMail=` ve `GET ...?token=` kullandığı için bu biçim bir sürüm daha çalışır: cevapta `Deprecation: true` başlığı olur ve uygulama logu yalnız sayıyı yazar (adres ya da bağlantı yazılmaz). Frontend gövdeye geçince GET kaldırılır.
- `eskylab` modunda mail uçları (`POST /api/users/register`, `POST /api/users/login`) `403` ve `{"success":false,"message":"...","code":"mail_login_closed"}` döner.
- Mail girişinin her reddi, mesajın yanında frontend'in okuyacağı bir `code` taşır. Mesaj insan içindir ve değişebilir; kod değişmez. Başarıda `code` yoktur.

  | `code` | Nerede | Anlamı |
  |---|---|---|
  | `invalid_school_mail` | `register`, `login` (`400`) | Adres okul adresi değil (`@std.yildiz.edu.tr`) ya da boş |
  | `banned` | `register`, `login`, oturumlu her uç (`403`) | Kişi ya da istek adresi yasaklı |
  | `rate_limited` | `register` (`429`) | Son bir saatte bu adrese 5 ya da bu ağdan `PLACE_LOGIN_LINKS_PER_IP_PER_HOUR` bağlantı istendi; ya da herkese birlikte `PLACE_LOGIN_LINKS_PER_TEN_MINUTES` (10 dakika) ya da `PLACE_LOGIN_LINKS_PER_DAY` (24 saat) doldu |
  | `mail_not_sent` | `register` (`503`) | Mail gönderilemedi (SMTP ya da SkyNotify); biraz sonra yeniden denenebilir. Bağlantı kaydı silinir, sınırlara sayılmaz; yalnız servisin yanıtı kaybolduysa kalır, çünkü mail yine de gelebilir |
  | `mail_login_closed` | `register`, `login` (`403`) | `eskylab` modu: e-skylab ile girilmeli |
  | `login_link_invalid` | `login` (`400`) | Bağlantı bilinmiyor, süresi dolmuş ya da (tek kullanımlık kipte) kullanılmış: yeni bağlantı istenmeli |
  | `session_ended` | oturumlu her uç (`401`) | Yetkili oturumun süresi doldu; yeniden giriş (sessiz e-skylab girişi yeter) |
- Mailden gelen bağlantı (`/play?token=...`) `PLACE_LOGIN_LINK_TTL` kadar geçerlidir. `POST /api/users/login` her başarılı açılışta `user_token` çerezine yeni, rastgele bir oturum değeri yazar; bağlantının kendi değeri hiçbir zaman oturum olmaz. `PLACE_LOGIN_LINK_SINGLE_USE=false` (varsayılan) iken bağlantı süresi dolana kadar yeniden giriş yapar, çünkü Outlook'un bağlantı tarayıcısı bağlantıyı öğrenciden önce açabilir; frontend girişi açık bir tıklamaya bağladığında `true` yapılır ve bağlantı yalnız bir kez giriş yapar. Süresi dolmuş ya da bilinmeyen bir bağlantı (tek kullanımlık kipte kullanılmış olan da) `{"success":false,...}` döner. Bir adrese saatte en çok 5 bağlantı gider; oturumlar bu sayıya girmez.
- Sınırlar aynı anda gelen isteklerde ve birden çok kopyada da tutar: bağlantının kaydı mailden önce, sayımla aynı kısa işlemde ve herkes için tek bir Postgres kilidi altında yazılır; mail beklenirken kilit ve bağlantı tutulmaz. Mail kesin gitmediyse kayıt silinir. Süreç o arada ölürse kayıt kalır ve sınırın süresi (10 dakika, bir saat, bir gün) dolunca sayılmaz olur.
- Çıkış her oturumda `POST /api/auth/eskylab/logout`'tur (form gönderimi, aşağıya bakın): mail oturumunu kapatıp frontend'e, e-skylab oturumunu Keycloak'ta da kapatıp frontend'e döner. `GET /api/users/logout` (fetch) canlı frontend için bir sürüm daha durur: yalnız Place oturumunu kapatır (kayıt ve `user_token`, `isAdmin` çerezleri silinir), Keycloak'a istek gitmez; cevapta `Deprecation: true` olur ve log yalnız sayıyı yazar. Frontend forma geçince kaldırılır.
- `GET /api/auth/session` frontend'in ekranlarını seçmesi içindir: oturum yoksa `{"loggedIn":false}`; varsa okul adresi, kaynak (`mail`/`eskylab`), rol (`user`/`moderator`/`admin`) ve yetkili oturumda bitiş (`endsAt`). Bitmiş yetkili oturumla gelen istek (bu uç dahil) `401` ve `session_ended` alır.

#### Oturum değerleri ve çerezler

- `user_tokens` giriş bağlantısının ve oturumun değerini değil, yalnız SHA-256 özetini (`token_hash`, küçük harfli hex) tutar; değer yalnız mailde ve çerezdedir. Tabloyu okuyan biri okuduğuyla giriş yapamaz. Değerler 128 bit rastgele olduğu için tuzsuz, hızlı bir özet yeterlidir; satır özetle bulunur, karşılaştırma sabit zamanlıdır.
- Önceki sürümlerin düz yazdığı değerler (`token` sütunu) her açılışta, uygulama istek almadan önce özetlenir ve sütun boşaltılır (`UserTokenHashing`); bakım işi de aynısını yapar. Açılış sırasında eski imajın düz yazdığı bir değer ilk kullanıldığında özetlenir. Böylece kimsenin oturumu düşmez, mailde bekleyen bağlantılar çalışmaya devam eder. `token` sütunu silinmez (eski imaj bu şemayla yine çalışır; geri dönülürse yalnız açık oturumlar yeniden giriş ister).
- `/api/userTokens/getAll` ve `/getUserToken` özeti ve Turnstile cevabını göstermez.
- `user_token` ve `isAdmin` çerezleri, verilirken de silinirken de `HttpOnly`, `Secure`, `SameSite=Lax`'tır. `Strict` değil: frontend'in middleware'i bu çerezleri sayfa açılışında okur; başka bir siteden (ör. web'deki bir mail istemcisinden) gelinen açılışta `Strict` çerez gönderilmez ve kişi girişsiz görünürdü.
- API'nin adı `place-api.yildizskylab.com`'dur ([ADR 0090](https://github.com/skylab-kulubu/e-skylab/blob/main/docs/adr/0090-product-hostnames-are-english-proper-names-stay-old-names-are-deleted.md); Cloudflare'in ücretsiz sertifikası `api.place.` gibi iki düzeyli adları kapsamaz). Frontend'in middleware'i çerezleri `place.`'te okuduğu için çerezlerin `Domain`'i ikisini de kapsar: `DOMAIN=yildizskylab.com`.
- Ad taşınırken (`PLACE_LEGACY_COOKIE_DOMAIN=place.yildizskylab.com`) frontend hâlâ `api.place.`'i çağırır: oraya canlı oturumla gelen her istek çerezleri `yildizskylab.com`'a taşır (`user_token`, yetkili oturumda `isAdmin`; süre oturumun kalan süresi) ve `place.yildizskylab.com`'daki eskilerini siler. Frontend `place-api.`'ye geçtikten sonra eski `Domain`'deki çerez yeni ada gitmez ve oradan silinemez: taşıma dönemi boyunca siteye hiç girmemiş biri frontend'de girişli görünür ama istekleri oturumsuz gider; tarayıcıda `place.yildizskylab.com` çerezlerini silmesi gerekir.
- CSRF: başka bir sitedeki sayfa `Lax` çerezleri POST ile gönderttiremez. Aynı sitedeki (`*.yildizskylab.com`) başka bir alt alan adı için `SameSite` koruma sağlamaz; onu CORS denetimi (`CorsConfig`, `/api/**`) durdurur: izinli olmayan bir `Origin`'den gelen istek uç çalışmadan `403` alır.
- CORS'ta production'da izinli tek köken `https://place.yildizskylab.com`'dur (`place.cors.allowed-origins`). Frontend'in yerel geliştirme sunucusu (`http://localhost:3000`) yalnız `dev` profiliyle (`SPRING_PROFILES_ACTIVE=dev`, `application-dev.properties`) eklenir; `http://` kökenler production'da yoktur.
- Tuval soketi (`/rplace`, SockJS üzerinden STOMP) aynı kökenlere açıktır (`WebSocketConfig`, aynı `place.cors.allowed-origins`). Başka bir kökendeki sayfa el sıkışmada ve SockJS'in `/info` isteğinde `403` alır; böylece bir ziyaretçinin tarayıcısı üzerinden sokete bağlanamaz (siteler arası WebSocket ele geçirme, CSWSH). `Origin` göndermeyen, tarayıcı olmayan istemciler bundan etkilenmez.
- Sokette yalnız sunucu yayın yapar (`/topic/pixels`, `/topic/fill`; `PixelController` kabul ettiği her piksel ve doldurmadan sonra). İstemci bağlanır, abone olur, heartbeat gönderir; gönderdiği her mesaj (STOMP `SEND`) `ERROR` ile reddedilir ve bağlantı kapanır (`WebSocketConfig`). Aksi halde basit broker bu mesajı bütün abonelere iletir ve soketi açabilen herkes giriş, bekleme süresi ve yasaklar olmadan canlı tuvallere sahte piksel çizebilirdi. Frontend piksel koymak için soketi değil HTTP'yi kullanır.
- İstemci adresi (yasaklar, saatlik bağlantı sınırı, piksel logları): bağlantı `PLACE_TRUSTED_PROXY_RANGES` içindeki bir vekilden (Traefik) geliyorsa `X-Forwarded-For` sağdan okunur ve vekil olmayan ilk değer istemcidir; soldaki değerleri istemci kendisi yazabildiği için hiçbir zaman kullanılmaz. Bağlantı başka bir yerden geliyorsa başlık yok sayılır ve bağlantının adresi kullanılır. Zincir boşsa, yalnız vekillerden oluşuyorsa ya da adres olmayan bir değerle bozuluyorsa da bağlantının adresi kullanılır. Adres her zaman tek yazımla saklanır (IPv6 RFC 5952). Kural core'un `internal/clientip`'iyle aynıdır (`ClientIp`). Vekil olmayan bir yerden gelen başlık logda en çok 10 dakikada bir sayı olarak görünür (adres yazılmaz): her istekte görünüyorsa Traefik aralığın dışındadır ve herkes aynı adresi paylaşıyordur.

#### Yasaklar

- Yasaklı kullanıcı ve yasaklı adres (yukarıdaki istemci adresi) her kapıda durur: bağlantı isteme (`register`), bağlantıyı açma (`login`; yasaktan önce gönderilmiş bağlantı da), e-skylab girişi (frontend'e `?sso=banned`) ve oturumla gelen her istek.
- Oturumla gelen istekte: yasaklı kullanıcının oturumu biter (kayıt ve çerezler silinir); yasaklı adresten kullanılan oturum bu istekte sayılmaz ama silinmez. Oturum isteyen uçlar `403` ve `{"success":false,"message":"Bu kullanıcı yasaklı!"}` (ya da IP mesajı) döner; herkese açık uçlar çalışır.
- Adres yasağı yetkili oturumu (piksel koymayı da) ve Place rolü olan e-skylab girişini durdurmaz: ortak bir ağda (kampüs) bir moderatör yasağı kaldıracak uca giremez hâle gelmesin. Kişi kendini yasaklayamaz.
- Moderatör ve admin uçları (`/api/bans/**`): `POST banUser?schoolMail=&reason=`, `POST banIp?ip=&reason=`, `POST unbanUser?schoolMail=[&reason=]`, `POST unbanIp?ip=[&reason=]`, `GET getBannedUsers`, `GET getBannedIps`, `GET getAuditLog`, `GET isUserBanned`, `GET isIpBanned`.
- Her yasaklama, yasak kaldırma ve whitelist değişikliği `moderation_audit_log`'a yazılır (eylem, hedef, gerekçe, yapanın Place kullanıcı kimliği ve oturum rolü, zaman) ve hiç değişmez; yasak kaldırılınca `banned_users`/`banned_ips` satırı silinir, geçmişi bu kayıt tutar. Uygulama logunda yalnız eylem ve yapan görünür, hedef (adres, e-posta) görünmez.

#### Whitelist

`whitelisted_mails` kayıtları silinmez, iptal edilir ve geri yüklenir ([ADR 0042](https://github.com/skylab-kulubu/e-skylab/blob/main/docs/adr/0042-durable-domain-records-are-archived-not-deleted.md)): `revoked_at` ve `revoked_by_id` iptalin zamanını ve yapanını tutar; iptal edilmiş kayıt hemen sayılmaz olur. Ekleme ucu yoktur ve bugün hiçbir giriş listeyi okumaz: liste eski etkinliklerin (okul dışı misafirler) kaydıdır. Listenin yeniden giriş kapısı olup olmayacağı ayrı bir karardır. Moderatör ve admin uçları: `GET /api/whitelistedMails?lifecycle=current|revoked|all` (varsayılan `current`), `POST /api/whitelistedMails/{id}/revoke`, `POST /api/whitelistedMails/{id}/restore` (ikisi de tekrarlanınca değişiklik yapmaz; aynı adresle etkin başka bir kayıt varken geri yükleme `409`, bilinmeyen kayıt `404`).

#### Metrikler

Metrikler Prometheus metnidir ve yalnız yönetim portundadır: `MANAGEMENT_SERVER_PORT` (varsayılan `8081`) üzerinde `GET /actuator/prometheus`. Traefik yalnız API portunu yönlendirir, metrikler Docker ağının içinde kalır (core'un `/v1/metrics`'i gibi); API portunda bu yol `404`'tür, actuator'ın başka hiçbir ucu açık değildir.

- Uygulama `MANAGEMENT_SERVER_PORT` yoksa ya da `SERVER_PORT` ile aynıysa açılmaz (metrikler Traefik'in yayımladığı porta düşmesin).
- Sunucuda okumak için (imajda `curl` yok, BusyBox `wget` var): `docker exec <Place görevinin konteyneri> wget -qO- http://localhost:8081/actuator/prometheus | grep place_mail_send_total`. Bu sayacı okuyup uyaran bir okuyucu henüz kurulmadı (core'un okuyucuları gibi).
- `place_mail_send_total{result="sent"|"failed"}`: gönderilmeye çalışılan mailler. `failed` artıyorsa SMTP'ye (ya da SkyNotify'a) ulaşılamıyor ya da giriş reddediliyor: kişiler giriş bağlantısı alamaz (`mail_not_sent`). Her başarısız gönderim logda `ERROR` satırıdır; yalnız istisna sınıfları (`MailSendException < MailConnectException < …`) ya da SkyNotify'ın durum kodu yazılır, adres yazılmaz.
- `http_server_requests_seconds{method,uri,status,outcome,exception}`: API isteklerinin süresi, platformun histogram kovalarıyla (`_bucket`, 5 ms … 10 s); gecikme yüzdelikleri ve altın sinyaller (istek sayısı, hata oranı, gecikme) bundan hesaplanır. `uri` yol şablonudur (`/api/pixelLogs/{id}` gibi), ham yol değil; eşleşmeyen istekte `UNKNOWN`, `NOT_FOUND` ya da `REDIRECTION` olur (sözleşmedeki `unmatched` yerine). Boot bir de `exception` etiketi ekler (istisna sınıfının adı, yoksa `none`). `GET /health` sayılmaz. Ad ve etiketler Spring Boot'unkidir; sözleşmedeki `http_server_request_duration_seconds{method,route,status_code}` adına izleme tarafında dönüştürülür.

#### Loglar ve izler

Platformun ortak sözleşmesi (core, SkyMail, SkyNotify ile aynı alanlar):

- **Loglar** stdout'a, satır başına bir JSON nesnesi (Spring Boot'un yapılandırılmış logu, platformun alanlarıyla: `PlaceLogFormat`); dosyaya yazılmaz. Alanlar: `time` (UTC, milisaniyeli RFC 3339), `level` (`debug`, `info`, `warn`, `error`), `msg`, `service` (`OTEL_SERVICE_NAME`), `logger`; istek ya da izli bir iş sırasında `request_id`, `trace_id` (32 hex), `span_id` (16 hex); hata satırında `stack_trace`. `dev` profilinde Spring Boot'un düz satırları kalır.
- **Erişim satırı:** her isteğin sonunda bir `info` satırı: `method`, `route` (eşleşen yol şablonu; eşleşmeyen istekte `unmatched`; ham yol ve sorgu dizesi hiç yazılmaz), `status`, `duration_ms`. `5xx` `error` satırıdır. Async istekler (SockJS'in HTTP aktarımları) satırını istek bitince yazar. `GET /health` ve yönetim portu erişim satırı yazmaz.
- Loglara sır, token, parola, ham IP, e-posta adresi ve sorgu dizesi yazılmaz.
- **İstek kimliği:** `X-Request-Id` başlığı yalnız `^[A-Za-z0-9._-]{1,128}$` ise kabul edilir, değilse yenisi (UUID) üretilir; yanıta geri yazılır, logda `request_id`'dir, Keycloak token isteğine ve SkyNotify isteğine eklenir (Cloudflare'e gitmez).
- **İzler:** Micrometer Tracing + OpenTelemetry. Yalnız W3C `traceparent`/`tracestate` okunur ve gönderilir (`baggage` yok); gelen `traceparent` sürdürülür, her iz örneklenir (gelen `traceparent` örneklenmemiş diyorsa o istek de örneklenmez). Giden istekler (Turnstile, Keycloak token isteği, SkyNotify) `traceparent` taşır. `GET /health` izlenmez. `OTEL_EXPORTER_OTLP_ENDPOINT` tanımlı değilse izler hiçbir yere gönderilmez. Standart `OTEL_*` değişkenlerini Spring Boot kendisi okur (yukarıdakiler dışında ör. `OTEL_SDK_DISABLED`, `OTEL_EXPORTER_OTLP_HEADERS`); loglar OTLP ile gönderilmez, stdout'tan okunur. Spring Security'nin kendi gözlemleri kapalıdır: her istek tek bir sunucu span'i üretir. `OTEL_PROPAGATORS` verilmez; verilirse (ör. `tracecontext,baggage`) baggage açılır ve istemcinin `baggage` başlığı Keycloak'a ve Cloudflare'e iletilir.

#### Veritabanı şeması

Şema `src/main/resources/db/migration` altındaki Flyway göçleriyle kurulur ve değişir; göçler açılışta, uygulama istek almadan önce koşar. Hibernate şemaya dokunmaz, yalnız varlıklarla uyuştuğunu denetler (`ddl-auto=validate`).

- **Boş veritabanı:** `V1` bütün tabloları kurar, sonrakiler ekler.
- **Flyway'den önceki veritabanı** (`flyway_schema_history` tablosu yok; eski bir yedek de böyledir): uygulama açılmaz ve hiçbir şeyi değiştirmez. Tek kopyayla, bir kez `SPRING_FLYWAY_BASELINE_ON_MIGRATE=true` ile açın, sonra değişkeni kaldırın: açık kalırsa boş bir veritabanında aynı anda açılan iki kopyadan biri düşebilir. O açılışta tablolar olduğu gibi kalır, `V1` koşmadan "bu sürümde" diye işaretlenir (`flyway_schema_history`), göç `V2`'den sürer. Şemasının `V1`'le aynı olduğu yayından önce şema dökümüyle (`pg_dump -s`) karşılaştırılır; `ddl-auto=update`'in değiştirmediği bir farkı `V3` kapatır; daha eski bir sürümden geliyorsanız önce son Flyway'siz sürümü bir kez açın.
- **Uyuşmazlık:** bir tablo ya da sütun eksikse ya da türü başkaysa uygulama açılmaz ve adını loga yazar. Fazla tablo ve sütunlar, tekil kısıtlar ve `NOT NULL` denetlenmez.
- **`V2`, okul adresi başına tek hesap:** büyük-küçük harfe bakmayan tekil indeks. Aynı adresle birden çok hesap varsa göç durur, hiçbir şey değişmez ve uygulama açılmaz: hangi hesabın kalacağına kişi karar verir, göç hesap silmez ve birleştirmez. Yayından önce sayın (salt okur; `0` olmalı):

  ```sql
  SELECT count(*) FROM (SELECT 1 FROM users WHERE school_mail IS NOT NULL
                        GROUP BY lower(school_mail) HAVING count(*) > 1) t;
  ```
- **`V3`, Flyway'den önceki veritabanını yenisiyle eşitler:** `authorities.role` denetimini (`CHECK`) kodun rol listesine getirir, büyük harfle kayıtlı okul adreslerini küçük harfe çevirir. Satır silmez; yeni veritabanında bir şey değiştirmez. Listede olmayan bir rol varsa durur ve uygulama açılmaz.
- **`V4`, `V5`, piksel kayıtları:** `pixel_logs.restored` sütunu (geri getirmenin yazdığı kayıt) ve iki indeks. İndeksler yazmayı durdurmadan kurulur (`CREATE INDEX CONCURRENTLY`); bunun için `V5` işlem dışında koşar ve Flyway kilidi açık bir işlemle değil oturumla tutar (`spring.flyway.postgresql.transactional-lock=false`). Kurulum, o an açık olan işlemlerin (ör. süren bir yedek) bitmesini bekler. Açılış yarıda kesilirse sonraki açılış yarım indeksi silip yeniden kurar. `V5` hata verip `flyway_schema_history`'ye başarısız yazıldıysa uygulama açılmaz: nedeni giderilince o satır silinir (`DELETE FROM flyway_schema_history WHERE version = '5' AND NOT success`) ve uygulama yeniden açılır.
- Birden çok kopya aynı anda açılabilir: Flyway veritabanında kilit alır, göçü biri koşar, öteki bekler.
- Yayımlanmış bir göç dosyası değiştirilmez, yenisi eklenir. Dağıtımda eski ve yeni sürüm bir süre aynı veritabanını kullandığı için bir göç önce ekler; eski sürümün kullandığı sütunu ancak sonraki bir yayın kaldırır.

#### Bakım

`PLACE_MAINTENANCE_ENABLED=true` (varsayılan) iken 15 dakikada bir: süresi geçmiş ama bir daha kullanılmamış yetkili oturumlar ve 10 dakikada dönülmemiş e-skylab girişleri silinir, düz kalmış giriş değerleri özetlenir. Normal oturumların sunucuda bitişi olmadığı için durur; kullanılmış ve süresi geçmiş bağlantılar saatlik sınırlar onları saydığı için durur.

#### Saklama ve imha

Kişisel verinin ne kadar saklanacağını ve süresi dolunca nasıl imha edileceğini platform belirler ([ADR 0062](https://github.com/skylab-kulubu/e-skylab/blob/main/docs/adr/0062-retention-periods-and-periodic-destruction.md)); bu kararın Place'e ait süreleri günlük bir işle uygulanır (`core/retention`). Place sürekli çalıştığı için süreler kayar: her satırın kendi zamanından ya da kişinin son etkinliğinden (son giriş, son piksel; hangisi yeniyse) sayılır. `EVENT_ENDED_AT` verilirse süre ondan da sayılır, geç olan geçerlidir. Yasağı süren hesaba ve son 90 günde etkin hesaba hiç dokunulmaz.

| Kural | Ne | Süre | Ne olur |
|---|---|---|---|
| `login_tokens` | `user_tokens` (giriş bağlantısı ve oturum özeti, IP, Turnstile cevabı) | satırın yazılışı + 90 gün | satır silinir (o oturum biter, kişi yeniden girer) |
| `pixel_log_ip` | `pixel_logs.placer_ip` | pikselin konuşu + 90 gün | IP boşalır; piksel kaydı (kim, ne, nerede, ne zaman) kalır |
| `banned_ip` | `banned_ips` | yasağın verilişi + 90 gün | satır silinir (IP yasağı biter) |
| `audit_ip_target` | IP yasağı denetim kayıtlarının hedefi ve gerekçesi | o IP'nin son yasak/kaldırma kaydı + 90 gün; yasak sürerken değil | boşalır; eylem, yapan ve zaman kalır |
| `banned_account` | `banned_users` | yasağın verilişi + 2 yıl (Place'te yasağın bitiş tarihi yok) | satır silinir |
| `audit_banned_target` | kullanıcı yasağı denetim kayıtlarının hedefi ve gerekçesi | yasağın kaldırılışı (kaldırılmadıysa verilişi) + 2 yıl; yasak sürerken değil | boşalır |
| `account` | `users.school_mail` | son giriş ya da son piksel + 1 yıl | boşalır; hesap satırı ve piksel kayıtlarındaki bağı kalır, artık kimseyi göstermez |
| `whitelist_mail` | `whitelisted_mails.mail` | kaydın son değişikliği (iptal, geri yükleme) + 1 yıl; hiç değişmemişse işin onu ilk gördüğü gün + 1 yıl | boşalır; kayıt kalır ([ADR 0042](https://github.com/skylab-kulubu/e-skylab/blob/main/docs/adr/0042-durable-domain-records-are-archived-not-deleted.md)) |
| `audit_whitelist_target` | whitelist denetim kayıtlarının hedefi | o adresin son kaydı + 1 yıl | boşalır |

- Son giriş giriş belirteçlerinden okunur. Belirteç 90 günde silindiği için iş her koşuda, kurallardan önce, kişinin son girişini `users.last_seen_at`'e yazar (dry-run'da da; kişisel veriyi değiştirmez). Hiç izi olmayan hesap (piksel yok, belirteç yok) ve hiç değişmemiş whitelist kaydı (`whitelisted_mails.retention_seen_at`) işin ilk koşusundan sayılır; böylece hiçbir satır seçilmeden kalmaz. Bu iki sütunu iş kendisi ekler (`ALTER TABLE`, 5 saniyelik kilit zaman aşımıyla).
- Adresi boşalmış whitelist kaydı iptal ya da geri yüklenebilir; denetim kaydına hedef olarak `anonim` yazılır.

Tuval (`pixels`, `final_pixels`) ve piksel kayıtlarının kişisel olmayan alanları silinmez.

- Kip `RETENTION_SWEEP_MODE`: `off` iş yok; `dry-run` (varsayılan) her kural için `apply`'ın değiştireceği satırları sayar, hiçbir şeyi değiştirmez; `apply` değiştirir. Dry-run ile apply aynı `WHERE` cümlesinden üretilir.
- Her örnek saatte bir bakar; aynı kipte ve aynı `EVENT_ENDED_AT` ile (verilmediyse boş) son 23 saatte `ok` ya da `partial` biten zamanlanmış koşu yoksa koşar (`retention_runs`'tan okunur; yeniden başlatma koşuyu tekrarlatmaz). Aynı anda tek koşu: Postgres advisory lock (`pg_try_advisory_lock`); kilidi dolu bulan koşu hiçbir şey yapmaz.
- `apply` en çok `RETENTION_SWEEP_BATCH_SIZE` satırı tek komutta, her parti kendi işleminde ve 30 saniyelik zaman aşımıyla değiştirir; saydığından fazlasını değiştirmez. Yarıda kalan koşuyu ertesi koşu sürdürür; ikinci koşu bir şey değiştirmez.
- Fren: `RETENTION_SWEEP_MAX_ROWS`'tan çok satır değiştirecek kural o gün reddedilir (`refused_large`, koşu `partial`); dry-run bunu `would_refuse_large` diye söyler. Bilerek geçmek için değişken o koşu için yükseltilir, sonra kaldırılır.
- Her koşu kişisiz bir makbuz yazar: `retention_runs` (kip, tetik, kullanılan etkinlik bitişi, zaman, durum, hata kodu) ve `retention_run_rules` (kural, tablo, eylem, eşik, `matched`, `changed`, durum). Hiçbir kod yolu bunları silmez. Log satırları aynı sayıları taşır, adres ya da IP taşımaz:
  `retention_rule rule=pixel_log_ip version=1 mode=dry-run status=dry_run table=pixel_logs action=empty cutoff=… matched=333000 changed=0 code=-`
  `retention_run id=12 mode=dry-run trigger=schedule status=ok event_ended_at=… matched=… changed=… code=-`
- Durumlar: `dry_run` (sayıldı), `ok` (değiştirildi), `would_refuse_large` / `refused_large` (fren), `failed` (hata kodu SQLSTATE), `config_error` (`EVENT_ENDED_AT` tarih değil; `apply` hiçbir şeyi değiştirmedi, koşu `event_ended_at_invalid` koduyla biter, günde bir kez).
- Bir yedek geri yüklenirse süresi geçmiş satırlar geri gelir; `apply` kipindeki ilk koşu onları yeniden işler.

#### Yetkiler (admin, moderatör)

Admin ve moderatör yetkisi yalnız Keycloak'taki `place` istemcisinin client rollerinden, yalnız e-skylab ile açılan oturumda gelir ([ADR 0060](https://github.com/skylab-kulubu/e-skylab/blob/main/docs/adr/0060-place-login-mode-is-configurable-and-roles-come-from-keycloak.md)). Roller yönetim panelinden verilir; platformun rol grupları `/ROLLER/PLACE-ADMIN` ve `/ROLLER/PLACE-MODERATOR`'dür ([e-skylab-keycloak](https://github.com/skylab-kulubu/e-skylab-keycloak)). Place'in `authorities` tablosu artık hiçbir yetki vermez (tablo, rollerin Keycloak'a taşınması için duruyor) ve moderatör ekle/çıkar uçları (`/api/users/addModerator`, `/api/users/removeModerator`) kaldırıldı.

- e-skylab girişinde ID token'daki `resource_access.<KEYCLOAK_CLIENT_ID>.roles` (varsayılan `resource_access.place.roles`) okunur: `place:admin` → `ROLE_ADMIN`, `place:moderator` → `ROLE_MODERATOR`; ikisi birden varsa `ROLE_ADMIN` (admin, moderatörün girebildiği her uca girer). Başka istemcilerin rolleri ve realm rolleri sayılmaz.
- Rol oturum kaydına yazılır (`user_tokens.role`) ve yetki yalnız oradan okunur. Böyle bir oturum *yetkili oturumdur*: `PLACE_ELEVATED_SESSION_TTL` (varsayılan 8 saat) sonra biter (`user_tokens.expires_at`). Süresi geçmiş oturumla gelen her istek `401` ve `{"success":false,...}` alır; oturum kaydı silinir, `user_token` ve `isAdmin` çerezleri silinir. Oturum normal kullanıcıya düşürülmez: frontend yeniden (sessizce) giriş yapar ve roller Keycloak'tan yeniden okunur; Keycloak'ta geri alınan bir rol en geç bu sürede düşer.
- Yetkili oturumun `user_token` ve `isAdmin=true` çerezleri oturumla aynı ömürdedir (varsayılan 8 saat).
- Diğer her oturum `ROLE_USER`'dır ve uzun sürer (çerez 1 yıl, sunucuda bitiş yok): mail ile açılanlar (veritabanında admin olsa bile), yetkili oturumlardan önceki sürümlerde açılmış oturumlar ve Place rolü olmayan e-skylab oturumları. Bu girişler `isAdmin` çerezi vermez; önceki bir oturumdan kalmış `isAdmin` çerezini siler.
- Moderatör ve admin uçları (`SecurityConfig`) ve piksel koyma beklemesinin (3 saniye) atlanması oturumun rolüne bakar.
- Alan doldurma ve geri getirme de denetim kaydına yazılır (`canvas_fill`, `canvas_bring_back`; alan ve renk).
- Geri getirme (`bringBackPixels`) alandaki her hücrenin son yerleştirmesini geri alır: hücre ondan önceki rengine, öncesi yoksa beyaza döner; hiç piksel konmamış hücreye dokunulmaz. Değişen her hücre için yapan yöneticiyle bir kayıt yazılır (`pixel_logs.restored`); bu kayıt yerleştirme sayılmaz. Bu yüzden arka arkaya istenirse bir kez geri alır, sonraki bir geri getirme de daha önce geri alınmış rengi getirmez. İş en çok 1000 hücrelik kısa işlemlerle yürür, piksel koyanlar alanın tamamını beklemez; işlemler arasında kısa bir ara vardır, açık ekranlara giden iletiler birikmesin. İstek geldikten sonra konan piksele dokunulmaz. Yarıda kalırsa aynı istek yeniden gönderilir.
- `place:moderator` kişileri ve pikselleri yönetir: yasaklar, denetim kaydı, piksel kayıtları ("bu pikseli kim koydu"), oturum kayıtları, whitelist, beklemesiz piksel. `place:admin` bunların hepsini ve tuvalin genelini değiştiren işleri yapar: alan doldurma (`fill`), alanı geri getirme (`bringBackPixels`), final resmi yükleme.

#### Final resim

`FINAL_PIXEL_ENABLED=true` iken konan her piksel, istenen renk ne olursa olsun, hücrenin `final_pixels`'teki rengini alır; resim oynandıkça ortaya çıkar. Final rengi olmayan hücreye bu kipte piksel konamaz.

- Resmi admin yükler: `PUT /api/finalPixels` ve gövde `[{"x":0,"y":0,"color":"ff4500"}, ...]` (renk: paletteki altı haneli, `0x`'siz, küçük harf yazım önerilir; tuvalin kabul ettiği öteki yazımlar da geçer. Siyah istisna: `000000` reddedilir, `0x000000` ya da `0` yazılır). Liste eskisinin yerine geçer. Önce bütünüyle denetlenir (boş değil, tuvaldekinden çok hücre yok, her hücrenin konumu var ve tuvalin içinde, paletteki bir renk, aynı hücre iki kez yok); bir hücre bozuksa `400` ve ilk bozuk hücreyi söyleyen mesaj döner, hiçbir şey değişmez. `final_pixels(x, y)` tekildir. Yükleme denetim kaydına yazılır (`final_pixels_replaced`, hücre sayısıyla).
- `GET /api/finalPixels/summary` (mod): `{"enabled":true,"count":160000,"canvasCells":160000}`.

#### e-skylab ile giriş (BFF)

Backend, Keycloak'ın (realm `e-skylab`) gizli istemcisi `place`'tir ve Authorization Code + PKCE (S256) akışını kendisi yürütür. Erişim ve yenileme token'ı saklanmaz ve tarayıcıya gitmez; tarayıcıda yalnız Place'in `user_token` çerezi durur ([ADR-0058](https://github.com/skylab-kulubu/e-skylab/blob/main/docs/adr/0058-admin-panel-keeps-tokens-on-its-server.md)'in yönü). Girişteki ID token yalnız çıkış ipucu olarak oturum satırında (`user_tokens.id_token_hint`) durur, satırla birlikte silinir (çıkış, yetkili oturumun bitişi), API'de görünmez ve loga yazılmaz; çıkışta `id_token_hint` olarak Keycloak'a gider. İstemci, `school_email` ve rol eşleyicileri e-skylab-keycloak'taki `config/create-place-client.sh` ile kurulur.

- `GET /api/auth/eskylab/login` tarayıcıyı Keycloak'a yönlendirir. İsteğe bağlı parametreler: `prompt=none` (sessiz giriş: Keycloak ekran göstermez) ve `returnTo` (girişten sonra dönülecek frontend yolu, ör. `/admin`; `/` ile başlamayan, başka bir siteye giden ya da bozuk bir değer `/` olur). Giriş, `KEYCLOAK_REDIRECT_URI`'deki adda başlamalı (production: `https://place-api.yildizskylab.com/api/auth/eskylab/login`): tarayıcıyı girişe bağlayan `__Host-` çerezi yalnız o ada gider.
  - `state`, `nonce` ve PKCE doğrulayıcısı sunucuda, `eskylab_login_attempts` tablosunda 10 dakika tutulur ve bir kez kullanılır. Giriş, başlatan tarayıcıya `__Host-place_eskylab` çereziyle (HttpOnly, Secure, SameSite=Lax, 10 dakika) bağlanır; başka bir tarayıcıda biten giriş reddedilir (login CSRF).
- `GET /api/auth/eskylab/callback` (Keycloak'ın döndüğü adres): kodu istemci sırrı ve PKCE doğrulayıcısıyla takas eder, ID token'ı doğrular (Keycloak'ın anahtarlarıyla imza, issuer, `aud` içinde `place`, nonce, `exp`, `iat`). Hesap yalnız `school_email` claim'inden bulunur (küçük harfe çevrilir; `SCHOOL_MAIL_ENABLED` açıkken okul adresi olmalı); hesap yoksa açılır; yasaklı kullanıcı ve (Place rolü yoksa) yasaklı adres giremez, frontend'e `?sso=banned` ile döner. Mail girişindeki oturumun aynısı açılır (`user_token`, aynı öznitelikler; Place rolü varsa yetkili oturum, yukarıya bakın) ve tarayıcı frontend'e (`returnTo` ya da `/`) döner.
  - Sessiz girişte e-skylab oturumu yoksa (`login_required` ve benzerleri) tarayıcı girişsiz olarak `…?sso=none` ile frontend'e döner; backend Keycloak'a tekrar yönlendirmez, döngü olmaz.
  - `school_email` claim'i yoksa (ya da boşsa) veya adres okul alan adı dışındaysa tarayıcı `…?sso=no_school_email` ile frontend'e döner; frontend kişiye Hesap Merkezi'nde YTÜ hesabını bağlamasını söyler. Adres loga yazılmaz.
  - Giriş 10 dakikadan uzun sürdüyse ya da zaten bittiyse `…?sso=login_expired` (yeniden başlatmak yeter), başka bir tarayıcıda başladıysa `…?sso=login_other_browser`, Keycloak'a ulaşılamıyorsa `…?sso=login_provider_unavailable`.
  - Başka her hata `…?sso=error` ile frontend'e döner; ayrıntı loga yazılır (token, kod ya da sır loga yazılmaz).
  - `returnTo` yönetim sayfalarıysa (`/admin` ya da `/admin/…`) ve kişinin Place rolü yoksa giriş yine olur (normal kullanıcı), ama tarayıcı `/?sso=no_place_role` ile tuvale döner; frontend "bu hesapta Place yetkisi yok" der. Yetkililerin giriş adresi: `https://place-api.yildizskylab.com/api/auth/eskylab/login?returnTo=/admin`.
- `POST /api/auth/eskylab/logout` çıkışın frontend'den form gönderimiyle (üst düzey gezinti, fetch değil) açılan biçimidir; `GET` çıkış yapmaz. Yalnız izinli bir kökenden (`PLACE_CORS_ALLOWED_ORIGINS`) gelen istek kabul edilir; `Origin` başlığı yoksa ya da başka bir kökense `403`, hiçbir şey değişmez. Place oturumunu `/api/users/logout` gibi kapatır (kayıt ve çerezler silinir; bitmiş yetkili oturum ve yasaklı kullanıcının oturumu da). Oturum e-skylab ile açılmışsa tarayıcı Keycloak'ın `end_session_endpoint`'ine gider (OpenID Connect RP-Initiated Logout: `id_token_hint`, `client_id=place`, `post_logout_redirect_uri` = frontend'de `returnTo` ya da `/`, girişteki gibi denetlenir). Keycloak e-skylab oturumunu onay sormadan kapatır ve tarayıcıyı frontend'e döndürür; ortak bilgisayarda sonraki ziyaret sessiz girişle önceki kişiye dönmez. İpucu olmayan eski oturumlarda Keycloak çıkışı bir kez onaylatır. Mail oturumu, oturumsuz istek, e-skylab ayarlarının eksik olması ya da Keycloak'a ulaşılamaması: tarayıcı doğrudan frontend'e döner. Yalnız `PLACE_FRONTEND_URL` yoksa `503`. Ön koşul: Keycloak'taki `place` istemcisinin geçerli çıkış dönüş adresleri (`post.logout.redirect.uris`) frontend'i kapsamalı (`https://place.yildizskylab.com/*`); yoksa Keycloak `Invalid redirect uri` gösterir.
- e-skylab ayarları eksikse (en azından `KEYCLOAK_CLIENT_SECRET` yoksa) giriş uçları (`login`, `callback`) `503` ve `{"success":false,"message":"..."}` döner (çıkış ucu Place oturumunu kapatıp frontend'e yönlendirir); açılışta eksik değişkenler loga yazılır. Mail girişi bundan etkilenmez.
- Oturum kaydının kaynağı `user_tokens.source` sütununda durur (`MAIL` ya da `ESKYLAB`; boşsa bu sütundan önceki bir mail oturumudur). Yetkili oturumun rolü `user_tokens.role`'de, bitişi `user_tokens.expires_at`'te durur; ikisi de başka her oturumda boştur.

## Testler

```sh
mvn test
```

CI `mvn -B verify` koşar. Docker çalışıyor olmalı: testler Testcontainers ile Postgres 17 açar, SMTP yerine GreenMail, SkyNotify yerine `FakeSkyNotify` kullanır ve Keycloak yerine `mock-oauth2-server`'ı (`ghcr.io/navikt/mock-oauth2-server`) bir konteynerde açar. Test sınıfları iki JVM'e dağılır; her JVM tek Postgres sunucusu açar (`PostgresTestcontainer`), her uygulama bağlamı onda kendi boş veritabanını alır ve göçleri baştan uygular. Test Postgres'i tmpfs üzerindedir. Cloudflare Turnstile yalnız `PlaceRolesTests`'te sahtesiyle değiştirilir.

| Test | Doğruladığı |
|---|---|
| `LoginCodeMailTests` | Giriş mailinin doğru adrese gittiği; bağlantının `PLACE_FRONTEND_URL`'e gittiği |
| `FrontendTests` | Maildeki bağlantının adresi (ayarlı, sondaki `/`, boşsa production) |
| `HealthTests`, `HealthControllerTests` | `GET /health`: oturumsuz `200`; havuz doluyken de `200`; veritabanı yoksa, bağlantı geçersizse ya da iki saniyede yanıt gelmezse `503`; aynı anda gelen 50 istek tek yoklamanın yanıtını alır |
| `SlowServicesTests` | Yanıt vermeyen SMTP sunucusu ve Turnstile isteği sınırsız bekletmez (SMTP yanıtı 15, Turnstile 5 saniye); yanıt vermeyen Keycloak mail isteklerini sıraya dizmez |
| `ConnectionsWhileWaitingTests` | SMTP ya da Turnstile beklenirken veritabanı bağlantısı tutulmaz; bekleme sırasında biten oturum geri gelmez |
| `LoginModeTests`, `BothLoginModeTests` | Giriş modları |
| `LoginLinkTests`, `ReusableLoginLinkTests`, `ExpiredLoginLinkTests` | Bağlantının kuralları (tek kullanımlık kip, varsayılan kip, süre) ve eski oturumların çalışmaya devam ettiği |
| `WhitelistedMailTests` | Beyaz liste ekleme ucunun kalktığı |
| `EskylabLoginTests` | e-skylab girişi uçtan uca (yönlendirme, dönüş, çerez, hesap eşleme, reddedilen durumlar, sessiz giriş, iki çıkış ucu, loglar) |
| `EskylabLoginModeTests` | e-skylab girişinin her modda açık olduğu |
| `AnswersTests`, `ApiErrorsTests` | Ret kodlarının HTTP durumu; servise varmadan reddedilen ya da beklenmedik hatayla biten isteklerin cevabı |
| `LoginRefusalCodeTests` | Mail girişinin her reddindeki `code` ve durum (okul dışı adres, saatlik sınır, bilinmeyen bağlantı) |
| `MailNotSentTests` | SMTP'ye ulaşılamayınca `mail_not_sent`, adressiz `ERROR` logu, `place_mail_send_total{result="failed"}` ve sayılmayan bağlantı |
| `SkyNotifyMailTests` | SkyNotify ile gönderim: istek, jetonun yenilenmesi, yanıt kaybolunca aynı anahtarla tek yeniden deneme, ulaşılamayınca `mail_not_sent`, yanıt kaybolunca duran ve çalışan, kesin rette silinen bağlantı, saatlik sınır, adressiz ve bağlantısız log, üç giriş modu |
| `SmtpAnswerLostTests` | SMTP sunucusu maili aldıktan sonra susar ya da koparsa mail gitmiş olabilir, açık bir rette gitmemiştir |
| `LoginLinkLimitTests` | Adres, ağ ve toplam (10 dakika, bir gün) sınırlarının aynı anda gelen isteklerde de tuttuğu, ayardan okunduğu, maili hiç gitmemiş bir kaydın bir saat sonra sayılmadığı |
| `MailSenderSettingsTests` | `PLACE_MAIL_SENDER` yokken SMTP; bilinmeyen değerde ve eksik SkyNotify ayarında uygulamanın açılmadığı |
| `FinalPixelTests` | Final resmin yüklenmesi (yerine geçme, bozuk hücrede hiçbir şeyin değişmemesi), özet, piksel konunca final rengi |
| `OpenApiTests` | `/v3/api-docs`'un herkese açık olduğu; Swagger arayüzünün olmadığı |
| `MetricsPortTests` | Metriklerin yalnız yönetim portunda olduğu; actuator'ın başka ucunun kapalı olduğu |
| `EskylabLoginNotConfiguredTests` | Ayarlar eksikken uçların `503` döndüğü |
| `PlaceRolesTests` | Yetkilerin yalnız Keycloak rollerinden geldiği (veritabanındaki roller, mail oturumları ve eski oturumlar yetkisiz; moderatör uçlarının kapısı; yetkili oturumun 8 saatte bitip silinmesi; çerez ömürleri; piksel beklemesi; kaldırılan uçlar) |
| `ElevatedSessionLifetimeTests` | `PLACE_ELEVATED_SESSION_TTL`'in çalıştığı |
| `TokenStorageTests` | Değerlerin yalnız özet olarak saklandığı; düz saklanmış eski değerlerin çalışmaya devam edip özetlendiği |
| `CookieAndCsrfTests` | Çerez öznitelikleri; başka bir origin'den gelen moderatör isteğinin ve production'da `http://` ile `localhost` kökenlerinin reddi |
| `LegacyCookieDomainTests` | Ad taşınırken çerezlerin yeni `Domain`'e taşınması |
| `DevProfileCorsTests` | `localhost:3000`'in yalnız `dev` profilinde izinli olduğu (tuval soketi dahil) |
| `WebSocketOriginTests` | Tuval soketinin production'da yalnız frontend'in kökeninden açıldığı (gerçek el sıkışmayla; başka kökenden `403`) |
| `PixelPlacementTests` | Öğrencinin piksel koyması (mail girişi, Turnstile, `addProtectedPixel`): kayıt, `/topic/pixels` yayını ve kişi başına 3 saniyede bir piksel sınırı, aynı anda gelen isteklerde de |
| `BringBackPixelsTests` | Alanı geri getirme: ikinci kez istenince geri alınmış rengin gelmemesi, yayınlanan renkler, parça parça işlemler, istek sürerken konan pikselin kalması, hücrenin geçmişi; aralıktaki pikseller (her hücre bir kez, uzun aralıkta bütün tuval); iki sorgunun da kayıt tablosunu baştan sona okumadığı |
| `WebSocketClientSendTests` | İstemcinin sokette yayın yapamadığı (başka bir izleyiciye ulaşmaz, `ERROR` alır; tek WebSocket mesajına sığdırılmış çok sayıda çerçeve logda tek satır bırakır) ve sunucu yayınlarının frontend'in abonelerine ulaştığı |
| `ClientIpTests` | İstemci adresinin `X-Forwarded-For`'dan nasıl seçildiği |
| `TurnstileServiceTests` | Turnstile denetimi yapılamadığında logda tek uyarı satırı (durum kodu; token ve sır yok) |
| `BanTests` | Yasakların her kapıda (sahte `X-Forwarded-For`'la da) tuttuğu, yasak kaldırma ve denetim kaydı; moderatörün oturumu açık yöneticiyi yasaklayamadığı, adres yasağının yöneticinin piksel koymasını durdurmadığı |
| `SchemaMigrationTests` | Göçler: varlıkların anlattığı sütunları kurdukları, boş veritabanı (iki kopya birden), Flyway'den önceki veritabanının istenmeden açılmaması ve yenisiyle aynı kısıtlara varması, çift okul adresinde ve tanınmayan rolde hiçbir şey değişmeden durma, `ddl-auto=update` ile açılan önceki sürümün şemaya bir şey eklememesi, yarıda kesilmiş indeks kurulumunun yeniden yapılması |
| `FirstLoginTests` | Aynı kişinin aynı anda iki ilk girişinin tek hesap açtığı |
| `MaintenanceTests` | Bakım işi |
| `WhitelistLifecycleTests` | Whitelist'in iptal/geri yükleme yaşam döngüsü; adresi boşalmış kaydın da iptal edilip geri yüklenebildiği |
| `RetentionSweepTests` | İmha işinin kuralları (süreler, dry-run ile apply'ın aynı satırları seçmesi, ikinci koşunun bir şey değiştirmemesi, kilit, fren, partiler, günlük zamanlama, kişisiz log) |
| `RetentionSettingsTests` | İmha ayarlarının okunması |
| `LiveFrontendRequestsTests` | Canlı frontend'in bugün gönderdiği isteklerin çalışmaya devam ettiği |

## CI

Denetimler [`.github/workflows/checks.yml`](.github/workflows/checks.yml)'dadır. Yol süzgeci yoktur; her PR'da ve `main`/`production` push'unda üç iş koşar. Bir dal için elle de başlatılır: `gh workflow run checks.yml --ref <dal>`. `production`'a doğrudan giden acil düzeltmede push denetimi başlatmadıysa `ghcr.yml` elle başlatılan koşunun yeşil `gate`'ini de kabul eder.

- **`test`:** JDK 21 (Temurin) ile `mvn -B verify` (Testcontainers, runner'ın Docker'ında). Ayrıca `examples/docker-compose.yml`'nin sözdizimi `docker compose config -q` ile denetlenir.
- **`image`:** imaj derlenir (`linux/amd64`), bir Postgres 17 servis konteynerine karşı açılır ve `GET /health` isteğinin `200` döndüğü yoklanır (oturum gerektirmez, veritabanını yoklar); imajın `HEALTHCHECK`'inin `healthy` dediği ve açık bir tuval bağlantısı varken `SIGTERM`'de düzgün kapandığı denetlenir. İmaj buradan GHCR'ye gönderilmez.
- **`gate`:** iki işin de geçtiğini denetler; `ghcr.yml` `main`'de aynı ağacın bu işini arar.

Öbür iş akışları e-skylab'ın ortak iş akışlarını ([ADR 0103](https://github.com/skylab-kulubu/e-skylab/blob/main/docs/adr/0103-products-are-versioned-with-semver-and-a-release-tags-the-image-built-once-on-main.md)) tam commit SHA'sıyla sabitlenmiş olarak çağırır: [`ghcr.yml`](.github/workflows/ghcr.yml) imajı yayımlar, [`surum.yml`](.github/workflows/surum.yml) sürüm etiketlerini ekler, [`pr.yml`](.github/workflows/pr.yml) PR başlığını (Conventional Commits) denetler, [`tarama.yml`](.github/workflows/tarama.yml) `production` ve `latest`'i haftada bir Trivy ile tarar.

## Dağıtım

- **`main`'e push:** imaj iki platform için bir kez derlenir (SBOM ve provenance, Trivy taraması): `:sha-<7>` hemen, `:sandbox` o commit'in testleri yeşil olunca. Canlıya dokunmaz.
- **`production`'a push:** `main`'de aynı ağacı yeşil test etmiş imaj yeniden derlenmeden `:production` ve `:sha-<7>` olur (ağaç `main`'de var ama test edilmiş imaj yoksa iş durur, derlemez; yalnız `main`'in hiç görmediği ağaç derlenir). Production kancası çağrılmaz: Dokploy uygulamasının imaj alanı özete (digest) sabittir, production'da hangi imajın koştuğu böyle kesin bilinir ([ADR 0103](https://github.com/skylab-kulubu/e-skylab/blob/main/docs/adr/0103-products-are-versioned-with-semver-and-a-release-tags-the-image-built-once-on-main.md)); yeni özeti yayın sihirbazı yazar ve dağıtır; kanca eski özeti yeniden dağıtırdı.
- **Kesintisiz dağıtım:** imajda `GET /health`'i soran bir `HEALTHCHECK` vardır (10 saniyede bir; açılışta 2 saniyede bir, 120 saniyeye kadar hoşgörü; art arda 6 başarısızlık). Swarm yeni kopyaya ancak sağlıklı olunca trafik verir, eskisini sonra durdurur (`start-first`). Dokploy'daki Health Check alanı boş kalır; doldurulursa imajdakinin yerine geçer.
- **Kapanış:** `SIGTERM` gelince yeni istek alınmaz, tuval soketleri kapatılır (tarayıcı yeniden bağlanır), süren istekler en çok 20 saniyede biter. Dokploy'da servisin Stop Grace Period'u 30 saniye olmalı; alan nanosaniyedir: `30000000000` yazılır (`30` yazılırsa eski kopya beklenmeden öldürülür). Varsayılan 10 saniyede kalırsa daha uzun süren istek yarıda kesilir.
- **Sürüm:** yayından sonra `vX.Y.Z` GitHub Release'i açılır; `surum.yml` aynı imaja `vX.Y.Z` (ve `vX.Y`, `vX`, `latest`) ekler, derlemez. Not ve sürüm Conventional Commits PR başlıklarından hesaplanır.
- Yayın, `main`'den `production`'a tek bir squash PR ile yapılır. Place'in sandbox ortamı yoktur.
- Uygulama etkinlik uygulamalarının ayrı Dokploy projesinde çalışır ([ADR 0057](https://github.com/skylab-kulubu/e-skylab/blob/main/docs/adr/0057-event-apps-run-in-their-own-dokploy-project.md)); sırlar o projenin OpenBao sağlayıcısından referansla gelir. Önünde Traefik vardır (`PLACE_TRUSTED_PROXY_RANGES`).

## Güvenlik ve kişisel veri ilkeleri

- Giriş bağlantısı ve oturum değerleri yalnız SHA-256 özeti olarak saklanır; Keycloak token'ları saklanmaz ve tarayıcıya gitmez (yalnız çıkış için ID token ipucu, oturum satırıyla birlikte silinir).
- Çerezler `HttpOnly`, `Secure`, `SameSite=Lax`; API ve tuval soketi yalnız izinli kökenlere açıktır.
- İstemci adresi yalnız güvenilen vekilden okunur; yasaklar, saatlik bağlantı sınırı ve piksel kayıtları için saklanır, uygulama logunda görünmez. Log adres, e-posta, token ya da sır taşımaz; yalnız sayı ve eylem.
- Saklama süreleri ve imha [Saklama ve imha](#saklama-ve-imha) tablosundadır (adres ve oturum 90 gün, kullanıcı yasağı 2 yıl, okul adresi son etkinlikten 1 yıl). Makbuzlar kişisizdir.
- Moderasyon eylemleri değişmeyen bir denetim kaydına yazılır.
- **Güvenlik açığı bildirimi:** açığı herkese açık issue olarak yazmayın; `info@yildizskylab.com` adresine e-postayla bildirin.

## Katkı

- `main`'den dal açın, PR'ı `main`'e gönderin; CI yeşil olmalı. `production` yalnız yayın PR'ıyla değişir.
- Commit ve PR dili Türkçedir; kısa, ne değiştiğini söyleyen bir başlık yazın.
- Yeni ortam değişkeni ekleyen değişiklik bu README'deki tabloyu ve `application.properties`'teki açıklamayı birlikte günceller.
- Mimari kararlar ve terimler e-skylab'dadır: [ADR'ler](https://github.com/skylab-kulubu/e-skylab/tree/main/docs/adr), [CONTEXT.md](https://github.com/skylab-kulubu/e-skylab/blob/main/CONTEXT.md).

## Ayrıntılı belgeler

Depoda ayrı bir `docs/` dizini yoktur; bu README tek belgedir. İlgili kararlar:

- [ADR-0042](https://github.com/skylab-kulubu/e-skylab/blob/main/docs/adr/0042-durable-domain-records-are-archived-not-deleted.md): kalıcı kayıtlar silinmez, arşivlenir (whitelist)
- [ADR-0057](https://github.com/skylab-kulubu/e-skylab/blob/main/docs/adr/0057-event-apps-run-in-their-own-dokploy-project.md): etkinlik uygulamaları ayrı Dokploy projesinde
- [ADR-0058](https://github.com/skylab-kulubu/e-skylab/blob/main/docs/adr/0058-admin-panel-keeps-tokens-on-its-server.md): token'lar sunucuda kalır (BFF)
- [ADR-0060](https://github.com/skylab-kulubu/e-skylab/blob/main/docs/adr/0060-place-login-mode-is-configurable-and-roles-come-from-keycloak.md): Place giriş modu ve Keycloak rolleri
- [ADR-0062](https://github.com/skylab-kulubu/e-skylab/blob/main/docs/adr/0062-retention-periods-and-periodic-destruction.md): saklama süreleri ve periyodik imha
- [ADR-0090](https://github.com/skylab-kulubu/e-skylab/blob/main/docs/adr/0090-product-hostnames-are-english-proper-names-stay-old-names-are-deleted.md): ürün alan adları (`place-api.`)
