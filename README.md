> Arsenal 0.5.4 accepts Singulo **1.0.x** (starting at 1.0.0) for the same Minecraft version and loader. For Singulo 1.0.0-rc3, keep Arsenal 0.5.2. For Singulo 0.30.x, keep Arsenal 0.4.2.

> Singulo Arsenal 0.4.2 targets Singulo 0.30.x on Minecraft 1.20.1 (Forge / NeoForge). Arsenal 0.4.1 remains the build for Singulo 0.28.x.

# Singulo Arsenal

## 0.4.1 compatibility update

Arsenal 0.4.1 requires Singulo 0.28.x for the same Minecraft version and loader. Use Arsenal 0.4.0 with Singulo 0.27.x.

## 0.4.0

Minecraft 1.20.1 / Forge or NeoForge: Arsenal 0.4.0 requires Singulo 0.27.x for the same loader.

Adds a hidden weapon. It stays out of the creative tab and JEI until you find what it is built from; picking that up unlocks its recipe.

## 0.3.6 compatibility update

Minecraft 1.20.1 / Forge / NeoForge: use Arsenal 0.3.6 with the matching Singulo 0.26.0 build. This release accepts the Singulo 0.26.x series; use older Arsenal releases with older Singulo versions.

## 0.3.5 compatibility update

Requires Singulo 0.24.0 or later. Install the matching Singulo build for your Minecraft version and loader. The sections below document older releases.

## 0.3.2 compatibility update

Singulo 0.21.0 integration update. See [verification notes](docs/development/singulo-0.21-compatibility.md). Historical release notes below describe earlier verification.

## 0.3.1 compatibility update

Singulo 0.20.0 integration update. See [verification notes](docs/development/singulo-0.20-compatibility.md). Historical 0.3.0 notes below describe original verification; this update retains the Singulo >=0.19.0 dependency policy.

[日本語](docs/player/ja.md) · [English](docs/player/en.md) · [装備仕様・レシピ](docs/arsenal.md)

**超伝導、縮退圧、ブラックホール。Singulo の物理を、そのまま身に着ける装備にする公式アドオンです。**
Minecraft 1.20.1（NeoForge / Forge）向け。Singulo の工場で作った素材から防具・武器・工具を作ります。どの装備も本体で扱う物理現象をひとつ題材にしていて、その現象が性能にも見た目にも出ます。

## 対応バージョン / Minecraft versions

Singulo 本体が必須です。Minecraft・ローダー・Singulo の版が合うファイルを選んでください。
Singulo is required. Choose the file that matches your Minecraft version, loader and Singulo version.

以下は **0.3.0** の範囲です。Singulo 0.19.0 以上が必須です。0.2.2 は Singulo 0.16.x–0.18.x 対応版です。
The table describes **0.3.0**, which requires Singulo 0.19.0 or newer. Arsenal 0.2.2 supports Singulo 0.16.x–0.18.x.

| Minecraft | ローダー / Loader | Java | Singulo | ソース / Source | ダウンロード / Download |
| --- | --- | --- | --- | --- | --- |
| **1.21.1** | **NeoForge** 21.1.256+ | **21** | 0.19.0+ | [1.21.1](https://github.com/GenichiMaruo/Singulo-Arsenal/tree/1.21.1) | [CurseForge](https://www.curseforge.com/minecraft/mc-mods/singulo-arsenal/files) |
| **1.20.1** | Forge 47.4.26+ / NeoForge 47.1.106+ | 17 | 0.19.0+ | [1.20.1](https://github.com/GenichiMaruo/Singulo-Arsenal/tree/1.20.1) | [CurseForge](https://www.curseforge.com/minecraft/mc-mods/singulo-arsenal/files) |

ファイル名は `Singulo-Arsenal-<版>-<Minecraft><ローダー>` で、末尾の `N` は NeoForge、`F` は Forge です。マルチプレイではクライアントとサーバーの両方に導入してください。
初回の 0.1.0 は GitHub Releases で配布しています。以後の版の配布先は [CurseForge](https://www.curseforge.com/minecraft/mc-mods/singulo-arsenal) です。このブランチでは 0.2.0 の機能と修正を Minecraft 1.20.1 向けに移植しています。
File names follow `Singulo-Arsenal-<version>-<Minecraft><loader>`, where `N` means NeoForge and `F` means Forge. Install it on both the client and the server.

## 何ができる？

- **3セットの防具を着る** — 磁場を押し出して浮かぶマイスナー防護服、受けた衝撃を圧力として溜める縮退圧装甲、背中にブラックホールを背負い、核パスタの相で性質が変わるコラプサー装甲。
- **物理で戦う** — 超伝導が破れて爆ぜるクエンチ・セイバー、真空の刃で防具を無視するカシミール刃、ロッシュ焦点で敵を引き伸ばす潮汐断裁刃、相対論的ジェットを撃ち出す降着ジェット砲。
- **電力で掘る**（0.2.0） — 鉱石を壁越しに探す SQUID 探査ピック、3×3 で崩す縮退圧ブレーカー、木を丸ごと倒す剪断ソー、鉱脈ごと吸い込む降着ドリル。どれも耐久値がなく、電力で動きます。
- **装備を組み替える**（0.2.0） — モジュール統合台で、ビットドローン、電力だけでの飛行、融解起爆、自動精錬、誘導給電、アイテム回収などの拡張モジュールを、装備の段階に応じて 1／3／5 個組み込めます。
- **本体の電力で動かす** — 装備は標準 FE で充電します。コラプサー級は質量ペレットを直接電力に変え、ペレットは質量ペレット缶にまとめて持ち歩けます。

**Singulo Arsenal** is the official equipment add-on for [Singulo](https://github.com/GenichiMaruo/Singulo) on Minecraft 1.20.1 (NeoForge / Forge). It adds three armor sets, four weapons and, from 0.2.0, four powered tools, each built around one piece of physics from the base mod: superconductivity, degeneracy pressure, tidal forces, relativistic jets. Gear runs on FE, takes upgrade modules at the Module Integrator, and the top tier feeds on mass pellets. Start with the [English guide](docs/player/en.md).

## ドキュメント

- [遊び方・開発資料の入口](docs/README.md)
- [日本語](docs/player/ja.md) · [English](docs/player/en.md)
- [装備仕様・レシピ](docs/arsenal.md)：数値、レシピの配置、製作コスト
- [公開・配布手順](docs/curseforge.md)

## 開発するには

Gradle 実行用の Java 21 JDK と Python 3 を用意します。ゲームと配布 JAR は Java 17 を使用します（Gradle の toolchain で取得）。対応するローダーの Singulo 本体 JAR を指定して起動します。

```sh
./gradlew --no-daemon build -Ploader=neoforge
./gradlew --no-daemon build -Ploader=forge
./gradlew runClient -PsinguloJar=/absolute/path/Singulo-0.19.0-1.20.1N.jar
```

出力は `build/neoforge/libs/Singulo-Arsenal-0.3.0-1.20.1N.jar` と `build/forge/libs/Singulo-Arsenal-0.3.0-1.20.1F.jar` です。

生成元と実装時の条件は[開発ガイド](docs/development/README.md)、検査と GameTest は[テスト手順](docs/development/testing.md)、配布は[公開・配布手順](docs/curseforge.md)を参照してください。

ライセンス: All Rights Reserved（Singulo 本体の表記に準拠）。

## 0.2.1 compatibility update / 互換性更新

Singulo 0.17.0 に対応しました。依存範囲を 0.16.x–0.17.x に広げ、CI の本体をレビュー済み 0.17.0 コミットへ固定しました。

The 0.2.1 compatibility build accepts Singulo 0.16.x and 0.17.x and validates integration against the released 0.17.0 source. See [verification notes](docs/development/singulo-0.17-compatibility.md).

## 0.2.2 compatibility update / 互換性更新

Singulo 0.18.x に対応する更新です。装備の動作・レシピ・保存データの形式は変更しません。

The 0.2.2 compatibility build accepts Singulo 0.16.x, 0.17.x and 0.18.x. See [verification notes](docs/development/singulo-0.18-compatibility.md).

## 0.3.0

Singulo 0.19.0 or newer is required. Cannon rendering and item-frame placement are corrected, old `jet_lance` stacks migrate to `jet_cannon`, and plain nihonium equipment is added. See [changelog](docs/curseforge/changelog-0.3.0.md).

Singulo 0.19.0 以上必須。ジェット砲の描画・額縁配置を修正し、旧 `jet_lance` を `jet_cannon` へ引き継ぎます。通常のニホニウム装備を追加しました。

Compatibility is verified with Singulo 0.19.0. The dependency range has no upper bound; future versions (including 0.20+) are allowed by the loader but have not been tested.
Singulo 0.19.0 で動作検証済みです。導入条件に上限はありませんが、0.20 以降を含む将来版の互換性は未検証です。
