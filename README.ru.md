[English](README.md) | **Русский**

# PixelPatcher

[![Platform](https://img.shields.io/badge/Android-14--17%20(API%2034--37)-3DDC84?logo=android&logoColor=white)](https://developer.android.com)
[![License: GPL v3](https://img.shields.io/badge/License-GPLv3-blue.svg)](LICENSE)
[![Permissions](https://img.shields.io/badge/Разрешение%20INTERNET-Отсутствует%20(100%25%20Оффлайн)-1A73E8)](#безопасность-и-приватность)

**PixelPatcher** — Android-приложение без Root-прав (Kotlin, Jetpack Compose, **Material 3 Expressive**) для снятия региональных сетевых ограничений **Google Pixel 6–11 (Tensor / Shannon)** на **Android 14–17**: включает **VoLTE, VoWiFi, VoNR, 5G SA/NSA, 3GPP EVS (HD+ Voice), UT/XCAP и Dual-SIM Backup Calling**.

Вместо ручной правки флагов и разбора `adb logcat` на компьютере PixelPatcher объединяет **настройку `CarrierConfig`**, **ремонт и бэкап IMS/XCAP APN в `telephony.db`** и **двухфазный «Живой тест» (VoWiFi IWLAN + VoLTE WWAN)** в одном полностью оффлайн-приложении.

---

## Ключевые возможности

### 1. Всё в одном без Root: IMS + APN
- **Раздельное управление по SIM** (поддержка Dual SIM: `pSIM + eSIM` / `Dual eSIM`): VoLTE, VoWiFi (включая роуминг), VoNR, 5G SA/NSA, UT/XCAP, Dual-SIM Backup Calling (`carrier_cross_sim_ims_available_bool`), 3GPP EVS (HD+ Voice) и безопасный VoWiFi SIP MSS (`1350`).
- **Настройка в 1 тап** с автоопределением оператора по `MCC/MNC` ([`carriers.json`](core/telephony/src/main/assets/presets/carriers.json)): МТС (`250-01`), МегаФон (`250-02`), Билайн (`250-99`), T2 / Tele2 (`250-20`), Yota (`250-11`), а также универсальный профиль **Universal 3GPP IMS** для остальных операторов.
- **Совместимость с Android 16 QPR2+ и Android 17:** использует in-process `am instrument --no-restart` + `UiAutomation.adoptShellPermissionIdentity()` для `ICarrierConfigLoader.overrideConfig`, плюс запись Persistent VoIMS opt-in (`siminfo`) и системных APN в `telephony.db`.
- **Профиль SIP User-Agent (Режим эксперта):** опциональная подмена профиля (Shannon / Galaxy S26) для сетей, фильтрующих Pixel по модели устройства.
- **APN Тюнер и ремонт:** аудит `content://telephony/carriers`, настройка `ims` и `xcap` (`hos`) APN с `IPV4V6`, `mtu_v4`/`mtu_v6 = 1420` и битовыми масками `LTE|IWLAN|NR` (`663552`) с обязательным **JSON-бэкапом** перед любым изменением.

### 2. Двухфазный «Живой тест» (`VoWiFi` + `VoLTE`) и матрица вердиктов 2×2
Автоматическая диагностика прямо на смартфоне без ПК и ручного чтения логов:
1. **CarrierConfig** — проверка применённых ключей VoLTE/VoWiFi/Cross-SIM и снимок исходных `wfc_ims_enabled` и `wfc_ims_mode`.
2. **Стек IMS** — анализ `dumpsys phone` (`ImsResolver`, `ImsServiceController`, готовность `MMTEL`) и живых `MmTelCapabilities`.
3. **Фаза A: VoWiFi (IWLAN)** — переключение строго через `ISub.setSubscriptionProperty` (`wfc_ims_enabled=1`, `wfc_ims_mode=2`, **Wi-Fi никогда не отключается**, поэтому Shizuku / Wireless Debugging не обрывается), проверка IWLAN IMS PDN (`ipsec*`) и SIP/ePDG по изолированному срезу `logcat -b radio -T`. Автоматически пропускается, если Wi-Fi отключён.
4. **Фаза B: VoLTE (WWAN / 4G)** — чистая изоляция `radio`-буфера после закрытия IWLAN (`wfc_ims_enabled=0`), опциональный 4-секундный цикл авиарежима для сброса кэша отказов модема и проверка сотового `VoPS`, `WWAN IMS PDN`, `DataFailCause` и SIP-ответов.
- **Гарантированный откат:** исходные значения `wfc_ims_enabled` и `wfc_ims_mode` всегда восстанавливаются в `finally { withContext(NonCancellable) }`, даже при отмене теста, уходе с экрана или ошибке IPC.
- **Матрица вердиктов 2×2 на понятном языке:** сразу показывает, где именно проблема — всё работает (`VoWiFi ОК + VoLTE ОК`), оператор режет сотовый LTE `ims` PDN (`VoWiFi ОК + VoLTE Ошибка`, например `USER_AUTHENTICATION`), роутер/провайдер режет IPSec/ePDG (`VoWiFi Ошибка + VoLTE ОК`, например `SIP 408`) или проблема на уровне настроек.

### 3. Простой режим, Режим эксперта и Watchdog
- **Простой режим (по умолчанию):** пошаговый мастер подключения, честное определение нативного VoLTE (без лишнего вмешательства), настройка в 1 тап, «Живой тест» и откат к стоку в 1 тап.
- **Режим эксперта (тумблер в Настройках):** поиск и правка любых ключей `CarrierConfig`, полноценный редактор APN (включая снятие `read_only` / `user_editable = 1`), выбор SIP User-Agent и живой фильтрованный просмотр `logcat -b radio`.
- **Watchdog (Ребут и OTA):** отслеживает `BOOT_COMPLETED` и изменение `Build.FINGERPRINT`, чтобы автоматически вернуть профиль или показать уведомление восстановления.

---

## Требования

| Параметр | Требование |
|---|---|
| **Устройство** | Google Pixel 6 – Pixel 11 (Tensor / Shannon; поддержка Dual SIM) |
| **Версия Android** | Android 14, 15, 16 (включая QPR2+) или 17 (`minSdk = 34`, `targetSdk = 37`) |
| **Привилегии** | [Shizuku](https://shizuku.rikka.app/), Shizuku-Next или Sui (запущенный через «Отладку по Wi-Fi», `UID 2000 / shell`) — **Root не требуется** |

---

## Безопасность и приватность

- **Строго 100% оффлайн — без `android.permission.INTERNET`:** PixelPatcher **вообще не запрашивает разрешение `android.permission.INTERNET`** (и `ACCESS_NETWORK_STATE`) в [`AndroidManifest.xml`](app/src/main/AndroidManifest.xml). Приложение физически не может открывать внешние сетевые соединения и ничего не отправляет наружу. Вся работа идёт локально через Shizuku Binder IPC (`UID 2000`).
- **Автоматическое маскирование PII:** при экспорте отчёта «Живого теста» или копировании `radio`-лога [`PiiRedactor`](core/diagnostics/src/main/kotlin/com/pixelpatcher/core/diagnostics/PiiRedactor.kt) автоматически скрывает IMEI, IMSI, ICCID, номера телефонов, SIP URI и IPv4/IPv6-адреса.
- **Без вмешательства в системные разделы:** не требует разблокировки загрузчика, не трогает `/system` и `/vendor`, не мешает Google Wallet, банковским приложениям и Play Integrity.
- **Полная обратимость:** автоматический JSON-бэкап APN перед любым изменением и кнопка **«Сбросить к стоку»** в 1 тап (`overrideConfig(subId, null)` + откат APN).
- **Защита данных:** `android:allowBackup="false"` запрещает выгрузку локальных снимков и логов в облачный бэкап Android.

---

## Установка из GitHub Releases

1. Скачайте актуальный подписанный `PixelPatcher-vX.Y.Z-release.apk` из раздела [**Releases**](https://github.com/Nelukin86/PixelPatcher/releases).
2. *(Рекомендуется)* Сверьте контрольную сумму APK с файлом `SHA256SUMS.txt` из релиза:
   ```bash
   sha256sum PixelPatcher-v1.0.0-release.apk
   ```
3. Установите APK на Pixel (при необходимости разрешите установку из неизвестных источников).
4. Установите и запустите **Shizuku** (или Shizuku-Next / Sui) через **Для разработчиков → Отладка по Wi-Fi**.
5. Откройте **PixelPatcher**, пройдите 3 шага мастера подключения и выдайте разрешение Shizuku.
6. На экране **Обзор** нажмите **«Настроить связь в 1 тап»**, а затем проверьте результат через **«Живой тест»**.

---

## Сборка из исходников

### Что потребуется
- **JDK 17 или JDK 21** (Temurin / OpenJDK)
- **Android SDK** с **Android 17 (`compileSdk 37.1`)** и Build Tools `36.0.0+`
- Gradle Wrapper (`./gradlew` / `gradlew.bat`, уже в репозитории — Gradle `9.5.1`)

### Debug-сборка и unit-тесты
```bash
git clone https://github.com/Nelukin86/PixelPatcher.git
cd PixelPatcher

# Прогон всех 59 unit-тестов (21 сьют)
./gradlew testDebugUnitTest

# Сборка Debug APK
./gradlew assembleDebug
```

### Подписанная Release-сборка (R8)
В release-сборке включены `isMinifyEnabled = true`, `isShrinkResources = true` и подпись V2/V3. Пароли и ключи **никогда** не хранятся в репозитории.

**Вариант A — локальный файл `keystore.properties` (игнорируется Git):**
1. Скопируйте [`keystore.properties.example`](keystore.properties.example) в `keystore.properties`:
   ```properties
   storeFile=keystore/pixelpatcher-release.jks
   storePassword=YOUR_STORE_PASSWORD
   keyAlias=pixelpatcher
   keyPassword=YOUR_KEY_PASSWORD
   ```
2. Запустите:
   ```bash
   ./gradlew assembleRelease
   ```

**Вариант B — переменные окружения (удобно для CI / GitHub Actions):**
```bash
export RELEASE_STORE_FILE=/path/to/pixelpatcher-release.jks
export RELEASE_STORE_PASSWORD=...
export RELEASE_KEY_ALIAS=pixelpatcher
export RELEASE_KEY_PASSWORD=...
./gradlew assembleRelease
```

Готовый подписанный APK появится по пути `app/build/outputs/apk/release/app-release.apk`.

---

## Архитектура

Clean Architecture + MVI (`ViewModel`, `StateFlow`, `SharedFlow`, Hilt, Coroutines), 5 модулей Gradle:

| Модуль | Назначение |
|---|---|
| `:app` | Экраны Jetpack Compose Material 3 Expressive (`Onboarding`, `Dashboard`, `Diagnostics`, `ApnTuner`, `Settings`, `Expert`), DI-граф Hilt, Watchdog перезагрузки/OTA |
| `:core:designsystem` | `MaterialExpressiveTheme`, динамические цвета Monet, векторные иконки Material Symbols, общие компоненты |
| `:core:privilege` | Интерфейс `PrivilegeBridge`, Shizuku/Sui AIDL `PixelShellUserService` (потоковая передача через `ParcelFileDescriptor`), адаптер loopback Local ADB |
| `:core:telephony` | Движок `CarrierConfig`, делегация `PixelInstrumentation` (Android 16/17), тюнер и JSON-бэкап APN в `telephony.db`, пресеты `carriers.json` |
| `:core:diagnostics` | Двухфазный `LiveDiagnosticsOrchestrator`, парсеры `dumpsys` и `logcat -b radio`, матрица вердиктов 2×2 (`VerdictMapper`), `PiiRedactor` |

---

## Благодарности и источники вдохновения

PixelPatcher — самостоятельная реализация на Kotlin, опирающаяся на технические подходы open-source сообщества Pixel/Android IMS:
- [kyujin-cho/pixel-volte-patch](https://github.com/kyujin-cho/pixel-volte-patch) и [tdrkDev/pixel-volte-patch](https://github.com/tdrkDev/pixel-volte-patch) — переопределение `ICarrierConfigLoader.overrideConfig` и исправления для Android 16 QPR2+
- [4plashy-disprized/pixel-ims-apn-tuner](https://github.com/4plashy-disprized/pixel-ims-apn-tuner) — настройка `ims`/`xcap` APN в `telephony.db`, битовые маски и persistent opt-in
- [RikkaApps/Shizuku-API](https://github.com/RikkaApps/Shizuku-API) (MIT) — транспорт UserService без Root
- [LSPosed/AndroidHiddenApiBypass](https://github.com/LSPosed/AndroidHiddenApiBypass) (Apache-2.0) — доступ к скрытым системным API

---

## Лицензия

Copyright (c) 2026 Nelukin86

PixelPatcher распространяется как свободное программное обеспечение под лицензией **GNU General Public License v3.0**. Полный текст см. в файле [LICENSE](LICENSE).
