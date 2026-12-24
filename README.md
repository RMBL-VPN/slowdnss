# SLOWDNS VPN

Android SlowDNS client using **DNSTT + SSH tunnel** with AES-256-GCM encrypted configuration files (`.dns`).

## Features

- SSH Through DNSTT
- Real Android `VpnService`
- AES-256-GCM encrypted `.dns` config files (Save / Import)
- Fixed SECRET_KEY (PBKDF2-HMAC-SHA256 + AES-256-GCM)
- Real-time connection log
- Material Design 3 UI inspired by DarkTunnel
- GitHub Actions automatic APK build

## Requirements

- Android 8.0+ (API 26)
- ARM64 device recommended
- DNSTT client binary for Android ARM64 (see below)

## Build

```bash
./gradlew assembleDebug
```

APK output: `app/build/outputs/apk/debug/app-debug.apk`

## DNSTT Binary

Place the DNSTT client binary at:

```
app/src/main/jniLibs/arm64-v8a/dnstt-client
```

You can build it from the official DNSTT source (Yawning/dnstt) targeting `android/arm64`.

A GitHub Actions workflow `build-dnstt.yml` is provided as a starting point.

## Config Format (`.dns`)

Encrypted binary format:

```
MAGIC (8 bytes) | VERSION (1 byte) | SALT (16 bytes) | NONCE (12 bytes) | CIPHERTEXT + GCM TAG
```

Payload is JSON:

```json
{
  "account": "username:password",
  "udp_dns": "1.1.1.1:53",
  "server_name": "ns.example.com",
  "public_key": "PUBLIC_KEY_DNSTT"
}
```

## Security Note

The SECRET_KEY is embedded in the APK and can be extracted via reverse engineering. This is by design for compatibility of `.dns` files across devices.

## License

Private / for educational purposes.
