# ぬりマス

## 概要

「ぬりマス」は、位置情報を利用した2人対戦型のリアルタイム陣地取りゲームです。

プレイヤーが実際に街を歩き、30m四方のグリッドに一定時間滞在することで、自分の陣地として獲得できます。相手の陣地を奪うこともでき、制限時間終了時の取得グリッド数で勝敗を決定します。

Androidアプリとして開発し、Mapboxによる地図表示とFirebaseによるデータ管理・プレイヤー間の情報同期を実装しています。

## 主な機能

- GPSによる現在位置の取得
- 歩行軌跡の記録と地図上への表示
- 歩行軌跡のFirestoreへの保存（ゲーム終了時）・読み込み
- 6桁のコードによるルーム作成・参加
- ゲーム範囲とグリッドの表示
- 一定時間の滞在によるグリッドの取得
- 相手が取得したグリッドの奪取
- Firestore Snapshot Listenerによる対戦相手の情報同期
- 残り時間のカウントダウン
- 取得したグリッド数による勝敗判定

## 使用技術

| 分類 | 技術 |
|---|---|
| プラットフォーム | Android |
| プログラミング言語 | Kotlin |
| ユーザーインターフェース | Jetpack Compose |
| 地図表示 | Mapbox Maps SDK |
| 位置情報 | Android Fused Location Provider |
| 認証 | Firebase Authentication（匿名認証） |
| データベース | Cloud Firestore |
| リアルタイム通信 | Firestore Snapshot Listener |

## 対戦ルール

| 項目 | 内容 |
|---|---|
| プレイヤー数 | 2人 |
| ゲーム時間 | 30分 |
| ゲーム範囲 | 600m × 600m |
| グリッドサイズ | 30m × 30m |
| グリッド取得条件 | 同じグリッド内に3秒以上滞在 |

- ルーム作成者と参加者の2人で対戦します。
- ゲーム範囲内を自由に歩き、グリッドを取得します。
- 相手が取得したグリッドも取得できます。
- 相手のグリッドを取得すると、所有者が相手から自分に変更されます。
- 制限時間終了時に取得しているグリッド数を比較し、勝敗を決定します。

### 勝敗判定

| 条件 | 結果 |
|---|---|
| 自分の取得マス数 ＞ 相手の取得マス数 | 勝利 |
| 自分の取得マス数 ＜ 相手の取得マス数 | 敗北 |
| 自分の取得マス数 ＝ 相手の取得マス数 | 引き分け |

## ゲームの流れ

A：ホスト（ルーム作成者）  
B：ゲスト（ルーム参加者）

1. Aがルーム作成ボタンを押す。
2. 現在位置を中心にゲーム範囲が設定され、6桁のルームコードが発行される。
3. Bがルームコードを入力して参加する。
4. A・Bそれぞれがスタートボタンを押し、位置情報の取得を開始する。
5. ゲーム範囲内を歩き、グリッドを取得していく。
6. ルーム作成から30分が経過するとゲームが終了する。
7. 取得したグリッド数を比較し、勝敗結果が表示される。

## グリッド取得の仕組み

GPSから取得した緯度・経度をもとに、ゲーム範囲の中心座標を基準として現在位置を判定します。

その位置が30m × 30mのグリッドのどこに該当するかを計算し、滞在時間に応じて取得処理を行います。

### 取得処理の流れ

```text
GPS位置情報を取得
        ↓
ゲーム範囲内か確認
        ↓
現在のグリッドを計算
        ↓
新しいグリッドに移動した？
    ┌───┴───┐
   Yes       No
    ↓         ↓
滞在開始時刻  滞在時間を計算
を記録          ↓
             3秒以上？
                ↓
             取得済みか確認
                ↓
             未取得なら取得
                ↓
       相手の所有マスなら削除
                ↓
          Firestoreに保存
                ↓
             地図を更新
```

## データベース構造

Cloud Firestoreを使用し、ユーザー・ルーム・歩行軌跡・取得グリッドを管理しています。

### ユーザー

```text
users/
└── {uid}
    ├── uid
    ├── createdAt
    └── currentRoom
```

### ルーム

```text
rooms/
└── {roomCode}
    ├── hostUid
    ├── guestUid
    ├── status
    ├── createdAt
    ├── centerLat
    ├── centerLng
    ├── radius
    ├── startTime
    ├── endTime
    │
    ├── routes/
    │   └── {uid}
    │       └── walks/
    │           └── {walkId}
    │               ├── uid
    │               ├── points
    │               │   ├── latitude
    │               │   └── longitude
    │               └── createdAt
    │
    └── grids/
        └── {uid}
            ├── uid
            ├── grids
            │   ├── row
            │   └── col
            └── updatedAt
```

## システム構成

```text
┌──────────────────────────────┐
│          Android App         │
│                              │
│       Jetpack Compose        │
│              │               │
│              ▼               │
│          Mapbox Map          │
│              │               │
│              ▼               │
│    Fused Location Provider   │
└──────────────┬───────────────┘
               │
               │ GPS Location
               ▼
       ┌─────────────────┐
       │    Game Logic   │
       │                 │
       │   Grid Check    │
       │   Grid Capture  │
       │   Territory     │
       │   Route         │
       │   Game Timer    │
       │   Winner Check  │
       └────────┬────────┘
                │
                ▼
       ┌─────────────────┐
       │     Firebase    │
       │                 │
       │  Authentication │
       │  Cloud Firestore│
       └────────┬────────┘
                │
                │ Snapshot Listener
                ▼
       ┌─────────────────┐
       │    Opponent     │
       │                 │
       │  Saved Route    │
       │    Territory    │
       └─────────────────┘
```

## 地図表示

Mapboxを利用して、ゲーム範囲・グリッド・歩行軌跡・取得済みグリッドを地図上に表示します。

| 表示内容 | 色 |
|---|---|
| 自分の歩行軌跡 | 赤 |
| 相手の歩行軌跡 | 青 |
| 自分の取得グリッド | 赤 |
| 相手の取得グリッド | 青 |
| ゲーム範囲 | 水色 |
| グリッド線 | 灰色 |

## リアルタイム同期

Cloud FirestoreのSnapshot Listenerを利用して、対戦相手の情報を監視します。

- **ルーム情報**：相手のUIDや参加状況を取得します。
- **歩行軌跡**：ゲーム終了時に保存された相手の軌跡を地図に表示します。
- **取得グリッド**：相手の取得状況を監視し、地図上の表示を更新します。
- **自分の取得グリッド**：Firestoreのデータを監視し、取得状況を復元・更新します。

歩行軌跡はゲーム終了時にFirestoreへ保存し、取得グリッドは取得のたびに反映します。

## 開発環境

| 分類 | バージョン |
|---|---|
| Android Studio | Quail 3 \| 2026.1.3 |
| Kotlin | 2.2.10 |
| Compile SDK | 37 |
| Target SDK | 37 |
| Min SDK | 26 |
| Android Gradle Plugin | 9.3.1 |
| Jetpack Compose BOM | 2026.02.01 |
| Mapbox Maps SDK | 11.5.0 |
| Firebase BOM | 34.17.0 |

## 開発形態・担当範囲

個人開発

企画、設計、実装、動作確認まで一通り担当しました。

## 工夫した点・苦労した点

2人のゲーム状態を同期する処理に苦労しました。

Firestoreの`addSnapshotListener`を利用して相手の取得グリッドの変更を監視し、取得状況がリアルタイムに相手の画面へ反映されるように実装しました。

## 画面イメージ

### ゲーム画面

<img width="201" height="443" alt="image" src="https://github.com/user-attachments/assets/9a5070d6-5d12-4415-9333-048e1c1ba7cd" />


### ルーム作成・参加画面

<img width="192" height="401" alt="image" src="https://github.com/user-attachments/assets/21bb2b87-6e0c-4b9f-b086-d1c16ec49059" />


### ゲーム終了画面
- 
<img width="177" height="379" alt="image" src="https://github.com/user-attachments/assets/8afa2f9d-960e-4212-ae84-37b288205929" />



## 実行環境の設定

このプロジェクトをビルドするには、MapboxとFirebaseの設定が必要です。

### Mapbox

1. Mapboxのアカウントを作成し、公開アクセストークンを取得します。
2. `app/src/main/res/values/strings.xml` にある `YOUR_MAPBOX_PUBLIC_TOKEN` を取得した公開アクセストークンに置き換えます。

### Firebase

1. Firebaseプロジェクトを作成します。
2. Androidアプリを登録します。
3. パッケージ名を `io.github.kuwabatakenonaka.test1` に設定します。
4. Firebase Authenticationで匿名認証を有効にします。
5. Cloud Firestoreを作成し、アプリの利用に適したセキュリティルールを設定します。
6. Firebaseから取得した `google-services.json` を `app/` 直下に配置します。

※ `google-services.json` はGit管理対象外です。各自のFirebaseプロジェクトの設定ファイルを使用してください。

## 今後の改善

- 同じグリッドを繰り返し取得した際に、色を濃くするなどの独自要素を追加する。
- ゲーム範囲の設定方法を、現在地中心の固定範囲から指定型に変更する。
- ストップボタンの追加する。
- 歩行軌跡のリアルタイム表示する。
