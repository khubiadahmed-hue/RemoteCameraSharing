# WebRTC & STUN/TURN Configuration Guide

## Default STUN Servers

`IceServerProvider.kt` configures Google's public STUN servers by default:
- `stun:stun.l.google.com:19302`
- `stun:stun1.l.google.com:19302`
- `stun:stun2.l.google.com:19302`

## Adding a TURN Server for Strict NATs / Cellular Networks

In production, symmetric NATs and corporate firewalls often block peer-to-peer UDP. Deploy a TURN server (such as `coturn`) and pass credentials to `IceServerProvider.buildIceServers(turnUrl, turnUsername, turnCredential)`:

- **STUN/TURN URL**: `turn:your-turn-domain.com:3478` or `turns:your-turn-domain.com:5349`
- **Transport**: UDP and TCP/TLS
- **Credentials**: Prefer short-lived time-limited TURN REST credentials fetched from your authenticated backend rather than hardcoding static secrets in the APK.

## Video Quality Presets

Configured in `VideoQualityPreset`:
- **LOW**: 640x360 @ 15 fps (400 kbps max)
- **MEDIUM**: 1280x720 @ 24 fps (1500 kbps max)
- **HIGH**: 1920x1080 @ 30 fps (3000 kbps max)
