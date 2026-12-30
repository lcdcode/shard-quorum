<<div align="center">

  <img src="fastlane/metadata/android/en-US/images/icon.png" alt="Logo comprised of a QR code split into colorful shards" width="300" height="300">

  <br>
  <img src="https://img.shields.io/github/downloads/lcdcode/shard-quorum/total?label=Downloads&style=for-the-badge&color=aac7ff&labelColor=0a305f">
  <br>
  <a href="https://f-droid.org/packages/com.lcdcode.shardquorum"><img alt="F-Droid" src="https://f-droid.org/badge/get-it-on.png" height="80"/></a>
  <a href="https://github.com/lcdcode/shard-quorum/releases"><img alt="GitHub" src="https://user-images.githubusercontent.com/69304392/148696068-0cfea65d-b18f-4685-82b5-329a330b1c0d.png" height="80"/></a>

</div>


**Icon hand-drawn by Kenneth Wagnon.**

# ShardQuorum

ShardQuorum is an offline Android app that encrypts a high-value secret and splits the key into a number of printable / hand-transcribable 'shards' or shares, a sufficient majority (or 'quorum') of which can reconstruct it, while fewer than this reveal nothing (information-theoretic security via Shamir's Secret Sharing).

While the app is the easiest way to recombine shards and decrypt the secret, every shard kit contains one shard plus everything needed to recover the secret once the minimum number of shards are brought back together; no app required!

Use cases: disaster-proof backup of a password-manager master passphrase, wallet seeds, LUKS keys, or another app's backup PIN; estate planning (e.g. 2-of-3 among family and a lawyer). Distribute shares physically (home, fireproof box, family, bank box) or digitally (Signal, Syncthing, someone taking a photo the screen); 3 out of 5 of which, for example, reconstruct the secret.



## AI Declaration

Written with assistance from Claude Code and Hermes with Opus and Fable, among others.

**All code is human reviewed and approved.**

For more information, see [AI-DECLARATION.md](docs/AI-DECLARATION.md)

## Methodology

- GF(256) field arithmetic (`:sskr`)
- Shamir split/combine with SLIP-39/SSKR digest scheme (`:sskr`)
- SSKR share serialization (BCR-2020-011 metadata envelope) + single-group facade
- Bytewords codec (BCR-2020-012) + CRC-32, byte-exact vs official spec vectors
- UR / CBOR wrapping for QR (tag #6.40309 / untagged `ur:sskr/`)
- KEK envelope (shard a random 256-bit key; store secret encrypted under it)
- Android `:app` module (Compose UI, CameraX QR, SAF export, FLAG_SECURE)

## Design decisions

- **Format: SSKR** (Blockchain Commons, BCR-2020-011), not SLIP-39. Byte-exact round-trip of arbitrary 32-byte secrets, no wallet-seed layer to implement, bytewords encoding ideal for hand transcription, UR-format QR. SLIP-39 left as possible v2 interop (both are GF(256) Shamir).
- **'Clean-room' written in Kotlin**, not a C port. SSKR's crypto core is SLIP-39's GF(256) Shamir math (bc-shamir is itself a C port of it); the algorithm is public and verifiable from first principles, so clean Kotlin is safer to audit and keeps licensing unambiguous, with no JNI surface.
- **KEK architecture**: generate a random 256-bit key, shard *that*, store the real secret encrypted under it. Shares stay valid when the secret changes; share size is fixed.
- **Zero network**: no `INTERNET` permission, ever; exports go through the system file picker (SAF) and the app has no built-in print feature. A Gradle `verifyNoNetwork` guard will fail the build if any network permission appears in the merged manifest (as in Mood Cairns).
- **Built on-device in Termux** (Kotlin, SDK 35, JDK 21), F-Droid target.

## Integrity (two independent layers)

1. **Embedded digest share.** The Shamir layer reserves x = 255 for the secret and x = 254 for a digest share carrying a 4-byte HMAC-SHA256 over the secret (the SLIP-39 scheme SSKR inherits). Reconstruction recomputes and verifies it, so assembling the wrong/insufficient/corrupt shares is caught *cryptographically*.
2. **Transcription CRC.** Bytewords appends a CRC-32, catching typos before the shares are even combined. A verify-after-transcription flow compensates for CRC-32 being weaker than SLIP-39's error-locating RS1024.

## Limitations

At split/reconstruct time the phone sees the whole secret. Shamir protects secret keys at rest and in distribution, not in use.

During sharing, another app or malware on your phone may capture multiple shards or they may be backed up somewhere in the clear. Similarly, a printer used to print all of the shards might phone home, or a network printer exposes the shares to other devices on the network. **The best method is a COMBINATION of _different_ methods, one for each shard.**

To print a shard, print its saved QR image or kit from another app. Prefer a USB or directly connected printer, avoid cloud or vendor print plugins (and "Save to Drive" style targets), never print more than one shard on the same printer, and cancel any stuck print job so it does not linger in the print queue.

## Recovery and longevity

Shards stay recoverable beyond this app. A clean-room recovery specification
([docs/RECOVERY-SPEC.md](docs/RECOVERY-SPEC.md)), known-answer vectors, and a
self-contained offline recovery page (`ShardQuorum-recover.html`, built from
`web/recover/`) can rebuild a secret with no Android dependency, and the spec is
written to be re-implementable by a programmer or an LLM if no shipped tool runs.
See [docs/RECOVERY-BUNDLE.md](docs/RECOVERY-BUNDLE.md). Storing the bundle ROOT
with your shards is a recommended manual step: each release's notes list its
ROOT, and the matching recovery bundle is attached to that release.

## References

- [https://en.wikipedia.org/wiki/Shamir%27s_secret_sharing](https://en.wikipedia.org/wiki/Shamir%27s_secret_sharing)
- [https://github.com/BlockchainCommons/crypto-commons/blob/master/Docs/README.md](https://github.com/BlockchainCommons/crypto-commons/blob/master/Docs/README.md)
- [https://github.com/bitcoin/bips/blob/master/bip-0032.mediawiki](https://github.com/bitcoin/bips/blob/master/bip-0032.mediawiki)
- [https://www.iana.org/assignments/cbor-tags/cbor-tags.xhtml](https://www.iana.org/assignments/cbor-tags/cbor-tags.xhtml)

## License

GPL-3.0-only - see [LICENSE](LICENSE).

ShardQuorum uses a clean-room implementation of the public Blockchain Commons SSKR (BCR-2020-011) and Bytewords (BCR-2020-012) specifications. The bytewords wordlist, vendored specs under `docs/reference/`, and reference test vectors are derived from Blockchain Commons material under the BSD-2-Clause Plus Patent License (compatible with GPLv3).

Bundled third-party components and their licenses are listed in [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md), which is also shown in the app under About > Open-source licenses. The build fails if a runtime dependency is missing from it.
