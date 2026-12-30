# 🛡️ Sonar Extended

**A feature-focused, open-source fork of [Sonar](https://github.com/jonesdevelopment/sonar) for Velocity.**

[![Target](https://img.shields.io/badge/Minecraft%20Java-1.21.11-4caf50)](https://www.minecraft.net/)
[![Platform](https://img.shields.io/badge/Velocity-3.4%20%2F%203.5-blue)](https://papermc.io/software/velocity)
[![License](https://img.shields.io/badge/License-GPL--3.0-blue)](../LICENSE)

Sonar Extended retains the original Sonar anti-bot engine, with extra configuration for trusted player names and automatic reconnect/backend routing. It is an independent fork, not an official Jones Development release.

**Current version:** `2.1.55-extended.2`, based on upstream Sonar 2.1.55 (commit `aae300162832fb5264aef14e25c08f164cf8b668`).

[Releases](https://github.com/Novtyx/sonar-extended/releases) · [Installation (English)](#installation) · [Инструкция (русский)](#инструкция)

## Features

- Original Sonar verification, map CAPTCHA, connection queue, rate limits, protocol checks, blacklists and statistics.
- Native Minecraft Transfer for Java 1.20.5+, preserving the public hostname and port; the player reconnects to Velocity before joining a real backend.
- Separate `whitelist.yml` for exact, case-insensitive trusted nicknames.
- Configurable initial-server routing by virtual host; native Velocity fallback if no configured registered server exists.
- Reload extension settings without restarting; invalid edits keep the previous valid configuration.
- Embedded standard runtime libraries in the distributed Velocity JAR.

## Installation

1. Download **Sonar-Extended-Velocity-2.1.55-extended.2.jar** from [Releases](https://github.com/Novtyx/sonar-extended/releases).
2. Stop Velocity, back up your existing Sonar JAR and `plugins/sonar` directory, and replace the old JAR. **Do not install both Sonar and Sonar Extended.** They intentionally share the plugin ID and data directory.
3. Use Java 21 and a compatible Velocity build. Tested on **Velocity 3.4.0-SNAPSHOT build 563 and 3.5.1 build 615**, targeting Minecraft Java 1.21.11 (protocol 774).
4. In `velocity.toml`, enable the native transfer feature in the existing section:

```toml
[advanced]
accepts-transfers = true
```

5. Start Velocity. Configure the existing transfer block in `plugins/sonar/config.yml`:

```yaml
verification:
  transfer:
    enabled: true
    use-handshake-hostname: true
    use-original-port: true
    destination-host: ""
    destination-port: 25565
```

If you use an SRV record, load balancer or a different public endpoint, explicitly set the public hostname and port and disable `use-handshake-hostname` when needed. Never specify a private backend address as the client transfer destination. Configure normal Velocity forwarding, and firewall the backend from direct public access. If native transfers are disabled, the original successful-verification reconnect message remains available.

### Trusted nicknames

Edit `plugins/sonar/whitelist.yml` (created automatically):

```yaml
names:
  - PlayerOne
  - Admin_2
```

Empty list: `names: []`. Names are exact and case-insensitive. On upgrade, the old `whitelist.names` property is migrated once. A separate existing YAML file is authoritative.

Other switches remain in `plugins/sonar/extended.properties`:

```properties
whitelist.enabled=true
whitelist.allow-offline-mode=false
route.default=
```

**Security:** A trusted name bypasses Sonar after the login-start packet, but does not bypass Velocity's own authentication. Nicknames are not authenticated in offline mode; a player can impersonate a listed nickname. Offline-mode exemption is disabled by default; only explicitly enable it on a closed, trusted network. Incoming connections can still be counted before a nickname is known.

### Backend routing

Use server names registered in `velocity.toml`, not IP addresses:

```properties
route.default=lobby,survival
route.host.play.example.org=survival,lobby
```

Unregistered server names are skipped. A missing valid route leaves the original Velocity selection unchanged. For connection failures to registered servers, use Velocity's native `try` and `forced-hosts`. Trusted players retain native routing.

### Commands

| Command | Purpose |
| --- | --- |
| `/sonarext` | Extension status |
| `/sonarext reload` | Reload `extended.properties` and `whitelist.yml` |
| `/sonar reload` | Reload original Sonar configuration |
| `/sonar statistics` | Original Sonar stats |
| `/sonar blacklist`, `/sonar verified` | Original administrative controls |

The extension command requires `sonar.extended.admin`.

## Инструкция

1. Скачай JAR из раздела [Releases](https://github.com/Novtyx/sonar-extended/releases), останови Velocity и замени старый Sonar (не оставляй два JAR одновременно).
2. Используй Java 21. В существующей секции `[advanced]` файла `velocity.toml` установи `accepts-transfers = true`.
3. В первом блоке конфигурации выше показаны параметры трансфера. По умолчанию клиент переподключается к публичному адресу Velocity, после чего прокси направляет его на backend.
4. В `plugins/sonar/whitelist.yml` перечисли ники в YAML-списке `names`:

```yaml
names:
  - Nick1
  - Nick2
  - Admin_3
```

5. После редактирования выполни `/sonarext reload`. Старый список автоматически переносится в отдельный YAML один раз. Для очистки используй `names: []`.
6. В `extended.properties` можно задать `route.default=lobby,survival` и маршруты `route.host.play.example.org=survival,lobby`. Имена должны совпадать с зарегистрированными backend-серверами в Velocity.

**Важно:** в `online-mode=false` ник можно подделать. Поэтому исключения по никам в offline-режиме по умолчанию отключены. Не включай `whitelist.allow-offline-mode=true` на открытом сервере. Не открывай приватные backend-порты напрямую в интернет.

[Подробная инструкция на русском](../packaging/README_RU.txt)

## Build and verification

The published artifact is a verified overlay of the pinned official Sonar release: the modified Java sources are compiled against real Velocity with Java 17 ABI using JDK 21, unchanged upstream classes are preserved, and pinned runtime libraries are bundled.

```bash
python packaging/fetch-dependencies.py
python packaging/build-overlay.py "/path/to/jdk-21/bin"
```

The build produces `dist/Sonar-Extended-Velocity.jar`. The fetch script validates SHA-256 for each input. A complete source tree is available here; upstream's normal Gradle build remains in the project, but the release uses the overlay build so it does not depend on unavailable snapshot repositories. See [Third-party notices](../packaging/THIRD_PARTY.txt).

**Verified:** 44 automated configuration/routing/transfer assertions, native startup and real loopback backend connections on both tested Velocity builds, whitelist bypass, valid YAML reload, invalid reload retaining the previous list, and verified transfer-intent reconnect.

**Not verified:** a complete manual Java-client CAPTCHA pass, Bedrock behavior, other third-party plugin combinations and production deployment. These tests are not a guarantee of immunity to bot attacks.

## Credits and license

Based on [jonesdevelopment/sonar](https://github.com/jonesdevelopment/sonar) by Jones Development and the Sonar contributors. Original authorship and GPL licensing are retained. The project is distributed under [GPL-3.0](../LICENSE); bundled dependency notices and source references are in `packaging/`. No upstream endorsement is implied.