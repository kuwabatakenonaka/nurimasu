package io.github.kuwabatakenonaka.test1

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.util.Log

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat

import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority

import com.mapbox.geojson.LineString
import com.mapbox.geojson.Point
import com.mapbox.maps.CameraOptions
import com.mapbox.maps.MapView
import com.mapbox.maps.Style
import com.mapbox.maps.extension.style.layers.generated.lineLayer
import com.mapbox.maps.extension.style.layers.properties.generated.LineCap
import com.mapbox.maps.extension.style.layers.properties.generated.LineJoin
import com.mapbox.maps.extension.style.sources.generated.GeoJsonSource
import com.mapbox.maps.extension.style.sources.generated.geoJsonSource
import com.mapbox.maps.extension.style.style
import com.mapbox.maps.plugin.locationcomponent.location
import com.mapbox.geojson.Feature
import com.mapbox.geojson.FeatureCollection

import io.github.kuwabatakenonaka.test1.ui.theme.Test1Theme

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.material3.OutlinedTextField

import com.mapbox.maps.extension.style.layers.generated.fillLayer
import com.mapbox.geojson.Polygon
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

import android.os.Handler
import android.os.Looper

import com.mapbox.geojson.MultiLineString

import com.google.firebase.firestore.ListenerRegistration

import androidx.compose.ui.unit.sp



class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        auth = FirebaseAuth.getInstance()
        db = FirebaseFirestore.getInstance()
        signInAnonymously()
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this)
        locationRequest = LocationRequest.Builder(
            Priority.PRIORITY_HIGH_ACCURACY,
            2000L
        ).build()
        enableEdgeToEdge()
        locationCallback = object : LocationCallback() {
            override fun onLocationResult(locationResult: LocationResult) {
                for (location in locationResult.locations) {

                    Log.d(
                        "GPS",
                        "Latitude=${location.latitude}, Longitude=${location.longitude}"
                    )

                    routePoints.add(
                        Point.fromLngLat(
                            location.longitude,
                            location.latitude
                        )
                    )

                    drawRoute()

                    updateCurrentGrid(
                        location.latitude,
                        location.longitude
                    )
                }
            }
        }

        setContent {
            Test1Theme {
                MapScreen(
                    onMapViewCreated = {
                        mapView = it

                        if (ContextCompat.checkSelfPermission(
                                this,
                                Manifest.permission.ACCESS_FINE_LOCATION
                            ) == PackageManager.PERMISSION_GRANTED
                        ) {
                            getCurrentLocation()
                        } else {
                            requestPermissionLauncher.launch(
                                Manifest.permission.ACCESS_FINE_LOCATION
                            )
                        }
                    },
                    onRouteSourceCreated = { routeSource = it },
                    onAreaSourceCreated = { areaSource = it },
                    onGridSourceCreated = { gridSource = it },
                    onOwnedGridSourceCreated = { ownedGridSource = it
                        drawOwnedGrid()},
                    onOpponentGridSourceCreated = { opponentGridSource = it
                        drawOpponentGrid()},
                    onOpponentRouteSourceCreated = { opponentRouteSource = it },
                    onStartClick = { startRecording() },
                    onStopClick = { stopRecording() },
                    onCreateRoomClick = { createRoom() },
                    onJoinRoomClick = { findRoom() },
                    roomCode = createdRoomCode,
                    joinRoomCode = joinRoomCode,
                    onJoinRoomCodeChange = { joinRoomCode = it },
                    gameResult = gameResult,
                    remainingTime = remainingTime
                )
            }
        }
    }


    private val requestPermissionLauncher =
        registerForActivityResult(
            ActivityResultContracts.RequestPermission()
        ) { isGranted ->
            if (isGranted) {
                getCurrentLocation()
            } else {
                // 拒否された場合
            }
        }

    private lateinit var fusedLocationClient: FusedLocationProviderClient

    private fun getCurrentLocation() {
        if (ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.ACCESS_FINE_LOCATION
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }

        fusedLocationClient.lastLocation
            .addOnSuccessListener { location ->
                if (location != null) {
                    Log.d(
                        "GPS",
                        "Latitude=${location.latitude}, Longitude=${location.longitude}"
                    )
                    mapView?.mapboxMap?.setCamera(
                        CameraOptions.Builder()
                            .center(
                                Point.fromLngLat(
                                    location.longitude,
                                    location.latitude
                                )
                            )
                            .zoom(15.0)
                            .build()
                    )
                } else {
                    Log.d("GPS", "現在地が取得できませんでした")
                }
            }
    }

    private var mapView: MapView? = null
    private lateinit var locationRequest: LocationRequest
    private lateinit var locationCallback: LocationCallback
    private val routePoints = mutableListOf<Point>()
    private val myPastFeatures = mutableListOf<Feature>()
    private var routeSource: GeoJsonSource? = null
    private var opponentRouteSource: GeoJsonSource? = null
    private var areaSource: GeoJsonSource? = null

    private fun drawRoute() {

        val features = mutableListOf<Feature>()

        // 過去のwalkを追加
        features.addAll(myPastFeatures)

        // 現在歩いているwalkを追加
        if (routePoints.size >= 2) {
            features.add(
                Feature.fromGeometry(
                    LineString.fromLngLats(routePoints)
                )
            )
        }

        routeSource?.featureCollection(
            FeatureCollection.fromFeatures(features)
        )
    }
    private fun drawGameArea() {

        val centerLat = gameCenterLat ?: return
        val centerLng = gameCenterLng ?: return

        val earthRadius = 6378137.0

        // 半径(gameRadius)だけ中心から離れた位置を計算
        val latOffset =
            (gameRadius / earthRadius) * 180.0 / PI

        val lngOffset =
            (gameRadius / earthRadius) * 180.0 / PI /
                    cos(centerLat * PI / 180.0)

        val points = listOf(

            // 左下
            Point.fromLngLat(
                centerLng - lngOffset,
                centerLat - latOffset
            ),

            // 左上
            Point.fromLngLat(
                centerLng - lngOffset,
                centerLat + latOffset
            ),

            // 右上
            Point.fromLngLat(
                centerLng + lngOffset,
                centerLat + latOffset
            ),

            // 右下
            Point.fromLngLat(
                centerLng + lngOffset,
                centerLat - latOffset
            ),

            // Polygonは最初の点に戻る必要がある
            Point.fromLngLat(
                centerLng - lngOffset,
                centerLat - latOffset
            )
        )

        val polygon = Polygon.fromLngLats(
            listOf(points)
        )

        areaSource?.featureCollection(
            FeatureCollection.fromFeatures(
                listOf(
                    Feature.fromGeometry(polygon)
                )
            )
        )

        Log.d("GameArea", "正方形ゲーム範囲描画")
    }

    private fun drawGrid() {

        val centerLat = gameCenterLat ?: return
        val centerLng = gameCenterLng ?: return

        val earthRadius = 6378137.0

        val lines = mutableListOf<List<Point>>()

        var x = -gameRadius

        while (x <= gameRadius) {

            val lng =
                centerLng +
                        (x / earthRadius) * 180.0 / PI /
                        cos(centerLat * PI / 180.0)

            val topLat =
                centerLat +
                        (gameRadius / earthRadius) * 180.0 / PI

            val bottomLat =
                centerLat -
                        (gameRadius / earthRadius) * 180.0 / PI

            lines.add(
                listOf(
                    Point.fromLngLat(lng, bottomLat),
                    Point.fromLngLat(lng, topLat)
                )
            )

            x += GRID_SIZE
        }
        var y = -gameRadius

        while (y <= gameRadius) {

            val lat =
                centerLat +
                        (y / earthRadius) * 180.0 / PI

            val leftLng =
                centerLng -
                        (gameRadius / earthRadius) * 180.0 / PI /
                        cos(centerLat * PI / 180.0)

            val rightLng =
                centerLng +
                        (gameRadius / earthRadius) * 180.0 / PI /
                        cos(centerLat * PI / 180.0)

            lines.add(
                listOf(
                    Point.fromLngLat(leftLng, lat),
                    Point.fromLngLat(rightLng, lat)
                )
            )

            y += GRID_SIZE
        }

        val multiLine = MultiLineString.fromLngLats(lines)

        gridSource?.featureCollection(
            FeatureCollection.fromFeatures(
                listOf(
                    Feature.fromGeometry(multiLine)
                )
            )
        )

        Log.d("Grid", "縦線=${lines.size}本")
    }

    private fun drawOwnedGrid() {

        val centerLat = gameCenterLat ?: return
        val centerLng = gameCenterLng ?: return

        val earthRadius = 6378137.0

        fun toPoint(x: Double, y: Double): Point {

            val lat =
                centerLat +
                        (y / earthRadius) * 180.0 / PI

            val lng =
                centerLng +
                        (x / earthRadius) * 180.0 / PI /
                        cos(centerLat * PI / 180.0)

            return Point.fromLngLat(lng, lat)
        }

        val features = mutableListOf<Feature>()

        // 取得済みのマスをすべて描画
        for ((row, col) in ownedGrids) {

            val x1 = -gameRadius + col * GRID_SIZE
            val y1 = -gameRadius + row * GRID_SIZE

            val x2 = x1 + GRID_SIZE
            val y2 = y1 + GRID_SIZE

            val polygon = Polygon.fromLngLats(
                listOf(
                    listOf(
                        toPoint(x1, y1),
                        toPoint(x1, y2),
                        toPoint(x2, y2),
                        toPoint(x2, y1),
                        toPoint(x1, y1)
                    )
                )
            )

            features.add(
                Feature.fromGeometry(polygon)
            )
        }

        ownedGridSource?.featureCollection(
            FeatureCollection.fromFeatures(features)
        )
    }

    private fun drawOpponentGrid() {

        Log.d(
            "Grid",
            "drawOpponentGrid実行 source=$opponentGridSource マス数=${opponentGrids.size}"
        )

        val centerLat = gameCenterLat ?: return
        val centerLng = gameCenterLng ?: return

        val earthRadius = 6378137.0

        fun toPoint(x: Double, y: Double): Point {

            val lat =
                centerLat +
                        (y / earthRadius) * 180.0 / PI

            val lng =
                centerLng +
                        (x / earthRadius) * 180.0 / PI /
                        cos(centerLat * PI / 180.0)

            return Point.fromLngLat(lng, lat)
        }

        val features = mutableListOf<Feature>()

        for ((row, col) in opponentGrids) {

            val x1 = -gameRadius + col * GRID_SIZE
            val y1 = -gameRadius + row * GRID_SIZE

            val x2 = x1 + GRID_SIZE
            val y2 = y1 + GRID_SIZE

            val polygon = Polygon.fromLngLats(
                listOf(
                    listOf(
                        toPoint(x1, y1),
                        toPoint(x1, y2),
                        toPoint(x2, y2),
                        toPoint(x2, y1),
                        toPoint(x1, y1)
                    )
                )
            )

            features.add(
                Feature.fromGeometry(polygon)
            )
        }

        opponentGridSource?.featureCollection(
            FeatureCollection.fromFeatures(features)
        )


        Log.d(
            "Grid",
            "相手の取得マスを描画しました: ${opponentGrids.size}マス"
        )
    }

    // 現在いるマスと、そこに入った時刻
    private var stayingGrid: Pair<Int, Int>? = null
    private var stayingStartTime: Long? = null

    // マス取得に必要な滞在時間
    private val GRID_STAY_TIME = 3_000L

    private fun updateCurrentGrid(
        latitude: Double,
        longitude: Double
    ) {

        val centerLat = gameCenterLat ?: return
        val centerLng = gameCenterLng ?: return

        val earthRadius = 6378137.0

        // 東西方向(m)
        val dx =
            (longitude - centerLng) *
                    PI / 180.0 *
                    earthRadius *
                    cos(centerLat * PI / 180.0)

        // 南北方向(m)
        val dy =
            (latitude - centerLat) *
                    PI / 180.0 *
                    earthRadius

        // ゲーム範囲外なら取得しない
        if (
            dx < -gameRadius ||
            dx > gameRadius ||
            dy < -gameRadius ||
            dy > gameRadius
        ) {
            Log.d(
                "Grid",
                "ゲーム範囲外です dx=$dx dy=$dy"
            )
            return
        }

        val gridX =
            kotlin.math.floor(
                (dx + gameRadius) / GRID_SIZE
            ).toInt()

        val gridY =
            kotlin.math.floor(
                (dy + gameRadius) / GRID_SIZE
            ).toInt()

        val currentGrid = Pair(gridY, gridX)

        Log.d(
            "Grid",
            "Grid=($gridY,$gridX)"
        )

        val now = System.currentTimeMillis()

        // 新しいマスに入った
        if (stayingGrid != currentGrid) {

            stayingGrid = currentGrid
            stayingStartTime = now

            Log.d(
                "Grid",
                "新しいマスに入りました Grid=$currentGrid"
            )

            return
        }

        // 同じマスにいる時間
        val startTime = stayingStartTime ?: return
        val stayingTime = now - startTime

        Log.d(
            "Grid",
            "マス滞在時間=${stayingTime}ms Grid=$currentGrid"
        )

        // 3秒以上同じマスにいたら取得
        if (stayingTime >= GRID_STAY_TIME) {

            // すでに取得済みなら何もしない
            if (ownedGrids.contains(currentGrid)) {
                return
            }

            captureGrid(currentGrid)
        }
    }

    private var isRecording = false
    private var createdRoomCode by mutableStateOf<String?>(null)
    private var joinRoomCode by mutableStateOf("")
    private var opponentUid: String? = null
    private var gameCenterLat: Double? = null
    private var gameCenterLng: Double? = null
    private var gameRadius = 300.0   // 単位：m
    private var gameHalfSize = 300.0
    private var gameStartTime: Long? = null
    private var gameEndTime: Long? = null
    private var remainingTime by mutableStateOf<String?>(null)
    private val remainingTimeHandler =
        Handler(Looper.getMainLooper())

    private var remainingTimeRunnable: Runnable? = null
    private var gameFinished by mutableStateOf(false)
    private var gameResult by mutableStateOf<String?>(null)
    private val gameEndHandler = Handler(Looper.getMainLooper())
    private var gameEndRunnable: Runnable? = null
    private val GRID_SIZE = 30.0   // 30m
    private val GAME_TIME_MINUTES = 30L
    private var gridSource: GeoJsonSource? = null
    private var currentGridX = 0
    private var currentGridY = 0
    private var ownedGridSource: GeoJsonSource? = null

    private val ownedGrids = mutableSetOf<Pair<Int, Int>>()

    private val opponentGrids = mutableSetOf<Pair<Int, Int>>()
    private var opponentGridSource: GeoJsonSource? = null

    private var myRouteListener: ListenerRegistration? = null
    private var roomListener: ListenerRegistration? = null


    private var myGridListener: ListenerRegistration? = null
    private var opponentRouteListener: ListenerRegistration? = null
    private var opponentGridListener: ListenerRegistration? = null


    private fun startRemainingTimeDisplay() {

        val runnable = object : Runnable {

            override fun run() {

                val endTime = gameEndTime

                if (endTime == null) {
                    remainingTime = null
                    return
                }

                val remainingMillis =
                    endTime - System.currentTimeMillis()

                if (remainingMillis <= 0) {
                    remainingTime = "00:00"
                    return
                }

                val totalSeconds = remainingMillis / 1000

                val minutes = totalSeconds / 60
                val seconds = totalSeconds % 60

                remainingTime =
                    String.format("%02d:%02d", minutes, seconds)

                remainingTimeHandler.postDelayed(this, 1000L)
            }
        }

        remainingTimeRunnable?.let {
            remainingTimeHandler.removeCallbacks(it)
        }

        remainingTimeRunnable = runnable

        runnable.run()
    }


    private fun scheduleGameEnd() {
        val endTime = gameEndTime

        if (endTime == null) {
            Log.d("Game", "終了時刻がありません")
            return
        }

        // 以前のタイマーがあれば解除
        gameEndRunnable?.let {
            gameEndHandler.removeCallbacks(it)
        }

        val now = System.currentTimeMillis()
        val delay = endTime - now

        Log.d(
            "Game",
            "終了タイマー設定 now=$now endTime=$endTime delay=$delay"
        )

        if (delay <= 0) {
            Log.d("Game", "すでに終了時刻を過ぎています")
            finishGame()
            return
        }

        gameEndRunnable = Runnable {
            Log.d("Game", "終了タイマーが発火しました")
            finishGame()
        }

        gameEndHandler.postDelayed(
            gameEndRunnable!!,
            delay
        )

        Log.d("Game", "ゲーム終了タイマーを設定しました")
    }
    private fun finishGame() {
        if (gameFinished) {
            Log.d("Game", "ゲームはすでに終了しています")
            return
        }

        gameFinished = true

        gameEndRunnable?.let {
            gameEndHandler.removeCallbacks(it)
        }
        gameEndRunnable = null

        Log.d("Game", "ゲーム終了時刻になりました")

        if (isRecording) {
            stopRecording {
                checkWinner()
            }
        } else {
            checkWinner()
        }
    }
    private fun startRecording() {
        if (isRecording) return

        val now = System.currentTimeMillis()

        if (gameStartTime == null || gameEndTime == null) {
            Log.d("Game", "ゲーム時間が取得できていません")
            return
        }

        if (now < gameStartTime!!) {
            Log.d("Game", "ゲーム開始前です")
            return
        }

        if (now >= gameEndTime!!) {
            Log.d("Game", "ゲームは終了しています")
            return
        }

        if (ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.ACCESS_FINE_LOCATION
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }

        isRecording = true
        routePoints.clear()

        fusedLocationClient.requestLocationUpdates(
            locationRequest,
            locationCallback,
            mainLooper
        )

        Log.d("GPS", "トラッキング開始")
    }

    private fun stopRecording(onFinished: (() -> Unit)? = null) {
        if (!isRecording) {
            onFinished?.invoke()
            return
        }

        isRecording = false
        fusedLocationClient.removeLocationUpdates(locationCallback)

        Log.d("GPS", "トラッキング停止")

        saveRoute()
        saveOwnedGrids(onFinished)
    }
    private fun saveRoute() {
        if (routePoints.isEmpty()) {
            Log.d("Firestore", "保存する軌跡がありません")
            return
        }

        if (joinRoomCode.isEmpty()) {
            Log.d("Firestore", "参加中のルームがありません")
            return
        }

        val uid = auth.currentUser!!.uid

        val points = routePoints.map { point ->
            hashMapOf(
                "latitude" to point.latitude(),
                "longitude" to point.longitude()
            )
        }

        val routeData: Map<String, Any> = hashMapOf(
            "uid" to uid,
            "points" to points,
            "createdAt" to System.currentTimeMillis()
        )

        db.collection("rooms")
            .document(joinRoomCode)
            .collection("routes")
            .document(uid)
            .collection("walks")
            .add(routeData)
            .addOnSuccessListener {
                Log.d("Firestore", "軌跡保存成功")
            }
            .addOnFailureListener {
                Log.e("Firestore", "軌跡保存失敗", it)
            }
    }
    private fun saveOwnedGrids(onFinished: (() -> Unit)? = null) {

        if (joinRoomCode.isEmpty()) {
            Log.d("Firestore", "参加中のルームがありません")
            return
        }

        val uid = auth.currentUser?.uid ?: return

        if (ownedGrids.isEmpty()) {
            Log.d("Firestore", "保存する取得マスがありません")
            onFinished?.invoke()
            return
        }

        val roomRef = db.collection("rooms")
            .document(joinRoomCode)

        val gridsRef = roomRef.collection("grids")

        // 自分以外のプレイヤーを取得
        gridsRef.get()
            .addOnSuccessListener { result ->

                val batch = db.batch()

                // 自分以外のユーザーの取得マスから、
                // 自分が今回取得したマスと重複するものを削除
                for (document in result.documents) {

                    if (document.id == uid) {
                        continue
                    }

                    val otherGrids =
                        document.get("grids") as? List<Map<String, Any>>
                            ?: continue

                    val remainingGrids = otherGrids.filter { grid ->

                        val row =
                            (grid["row"] as? Long)?.toInt()

                        val col =
                            (grid["col"] as? Long)?.toInt()

                        if (row == null || col == null) {
                            true
                        } else {
                            !ownedGrids.contains(
                                Pair(row, col)
                            )
                        }
                    }

                    // 相手のデータを更新
                    batch.update(
                        document.reference,
                        "grids",
                        remainingGrids
                    )
                }

                // 自分の取得マスを保存
                val grids = ownedGrids.map { (row, col) ->
                    hashMapOf(
                        "row" to row,
                        "col" to col
                    )
                }

                val gridData = hashMapOf(
                    "uid" to uid,
                    "grids" to grids,
                    "updatedAt" to System.currentTimeMillis()
                )

                batch.set(
                    gridsRef.document(uid),
                    gridData
                )

                // まとめて反映
                batch.commit()
                    .addOnSuccessListener {

                        Log.d(
                            "Firestore",
                            "取得マス保存成功 マス数=${ownedGrids.size}"
                        )
                        onFinished?.invoke()

                    }
                    .addOnFailureListener {

                        Log.e(
                            "Firestore",
                            "取得マス保存失敗",
                            it
                        )
                        onFinished?.invoke()
                    }
            }
            .addOnFailureListener {

                Log.e(
                    "Firestore",
                    "相手の取得マス取得失敗",
                    it
                )
            }
    }

    private fun captureGrid(
        grid: Pair<Int, Int>
    ) {
        Log.d(
            "GridDebug",
            "=== マス取得開始 === Grid=$grid / owned=${ownedGrids.contains(grid)} / opponent=${opponentGrids.contains(grid)}"
        )

        if (joinRoomCode.isEmpty()) {
            return
        }

        val uid = auth.currentUser?.uid ?: return

        val roomRef = db.collection("rooms")
            .document(joinRoomCode)

        val gridsRef = roomRef.collection("grids")

        gridsRef.get()
            .addOnSuccessListener { result ->

                Log.d(
                    "GridDebug",
                    "Firestore取得完了: grid=$grid / documents=${result.size()}"
                )

                val batch = db.batch()

                // 相手の取得マスから、このマスを削除
                for (document in result.documents) {

                    if (document.id == uid) {
                        continue
                    }

                    val otherGrids =
                        document.get("grids") as? List<Map<String, Any>>
                            ?: continue

                    val hasTargetGrid = otherGrids.any { otherGrid ->

                        val row =
                            (otherGrid["row"] as? Long)?.toInt()

                        val col =
                            (otherGrid["col"] as? Long)?.toInt()

                        row == grid.first &&
                                col == grid.second
                    }

                    Log.d(
                        "GridDebug",
                        "Firestore相手確認: uid=${document.id} / Grid=$grid / 相手が所有=$hasTargetGrid"
                    )

                    val remainingGrids =
                        otherGrids.filter { otherGrid ->

                            val row =
                                (otherGrid["row"] as? Long)?.toInt()

                            val col =
                                (otherGrid["col"] as? Long)?.toInt()

                            row != grid.first ||
                                    col != grid.second
                        }

                    batch.update(
                        document.reference,
                        "grids",
                        remainingGrids
                    )
                }

                // 自分の現在の取得マスを取得
                ownedGrids.add(grid)
                Log.d(
                    "GridDebug",
                    "ローカル取得後: Grid=$grid / owned=${ownedGrids.contains(grid)} / opponent=${opponentGrids.contains(grid)}"
                )

                val myGrids = ownedGrids.map { (row, col) ->
                    hashMapOf(
                        "row" to row,
                        "col" to col
                    )
                }

                val gridData = hashMapOf(
                    "uid" to uid,
                    "grids" to myGrids,
                    "updatedAt" to System.currentTimeMillis()
                )

                batch.set(
                    gridsRef.document(uid),
                    gridData
                )

                Log.d(
                    "GridDebug",
                    "Firestore書き込み直前: Grid=$grid / owned=${ownedGrids.contains(grid)} / opponent=${opponentGrids.contains(grid)}"
                )

                batch.commit()
                    .addOnSuccessListener {

                        Log.d(
                            "GridDebug",
                            "Firestore書き込み成功: Grid=$grid / owned=${ownedGrids.contains(grid)} / opponent=${opponentGrids.contains(grid)}"
                        )

                        drawOwnedGrid()
                    }
                    .addOnFailureListener { e ->

                        // Firestore保存に失敗した場合は、
                        // ローカルの取得状態も元に戻す
                        ownedGrids.remove(grid)

                        Log.e(
                            "Grid",
                            "マス取得失敗",
                            e
                        )
                    }
            }
            .addOnFailureListener { e ->

                Log.e(
                    "Grid",
                    "取得マス確認失敗",
                    e
                )
            }
    }


    private lateinit var auth: FirebaseAuth
    private fun signInAnonymously() {

        auth.signInAnonymously()
            .addOnCompleteListener(this) { task ->

                if (task.isSuccessful) {

                    val uid = auth.currentUser!!.uid

                    Log.d("Firebase", "ログイン成功 UID=$uid")

                    db.collection("users")
                        .document(uid)
                        .get()
                        .addOnSuccessListener { document ->

                            if (document.exists()) {

                                val currentRoom = document.getString("currentRoom")

                                if (currentRoom != null) {
                                    joinRoomCode = currentRoom

                                    Log.d(
                                        "Firestore",
                                        "現在のルームを復元: $currentRoom"
                                    )
                                    loadMyRoute()
                                    loadOpponentUid()
                                    loadGameArea()
                                } else {
                                    Log.d(
                                        "Firestore",
                                        "currentRoomがありません"
                                    )
                                }

                            } else {

                                val userData = hashMapOf(
                                    "uid" to uid,
                                    "createdAt" to System.currentTimeMillis()
                                )

                                db.collection("users")
                                    .document(uid)
                                    .set(userData)
                                    .addOnSuccessListener {
                                        Log.d("Firestore", "ユーザー情報を新規作成")
                                    }
                                    .addOnFailureListener {
                                        Log.e("Firestore", "ユーザー情報作成失敗", it)
                                    }
                            }
                        }
                        .addOnFailureListener {
                            Log.e(
                                "Firestore",
                                "ユーザー情報取得失敗",
                                it
                            )
                        }

                } else {

                    Log.e("Firebase", "ログイン失敗", task.exception)

                }
            }
    }
    private lateinit var db: FirebaseFirestore
    private fun createRoom() {
        val roomCode = (100000..999999).random()
        val uid = auth.currentUser!!.uid
        if (ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.ACCESS_FINE_LOCATION
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }

        fusedLocationClient.lastLocation
            .addOnSuccessListener { location ->

                if (location == null) {
                    Log.d("Room", "現在地取得失敗")
                    return@addOnSuccessListener
                }

                Log.d(
                    "Room",
                    "現在地取得成功 緯度=${location.latitude} 経度=${location.longitude}"

                )

                // 以前のルームのリスナーを解除
                myRouteListener?.remove()
                myRouteListener = null

                myGridListener?.remove()
                myGridListener = null

                opponentRouteListener?.remove()
                opponentRouteListener = null

                opponentGridListener?.remove()
                opponentGridListener = null

                roomListener?.remove()
                roomListener = null

// 以前のルームのデータを消す
                routePoints.clear()
                myPastFeatures.clear()
                ownedGrids.clear()
                opponentGrids.clear()
                gameFinished = false
                gameResult = null

                drawRoute()
                drawOwnedGrid()
                drawOpponentGrid()
                opponentRouteSource?.featureCollection(
                    FeatureCollection.fromFeatures(emptyList())
                )
                gameCenterLat = location.latitude
                gameCenterLng = location.longitude
                drawGameArea()
                drawGrid()

                val startTime = System.currentTimeMillis()

                val endTime =
                    startTime + GAME_TIME_MINUTES * 60 * 1000
                gameStartTime = startTime
                gameEndTime = endTime

                startRemainingTimeDisplay()

                scheduleGameEnd()

                val roomData = hashMapOf(
                    "hostUid" to uid,
                    "status" to "waiting",
                    "createdAt" to System.currentTimeMillis(),

                    "centerLat" to gameCenterLat,
                    "centerLng" to gameCenterLng,
                    "radius" to gameRadius,

                    "startTime" to startTime,
                    "endTime" to endTime
                )

                db.collection("rooms")
                    .document(roomCode.toString())
                    .set(roomData)
                    .addOnSuccessListener {
                        createdRoomCode = roomCode.toString()
                        joinRoomCode = roomCode.toString()

                        Log.d("Room", "ルーム作成成功 コード=$roomCode")
                        loadMyRoute()
                        loadOpponentUid()
                        loadOwnedGrids()

                        db.collection("users")
                            .document(auth.currentUser!!.uid)
                            .update("currentRoom", roomCode.toString())
                            .addOnSuccessListener {
                                Log.d("Firestore", "currentRoom更新成功")
                            }
                            .addOnFailureListener {
                                Log.e("Firestore", "currentRoom更新失敗", it)
                            }
                    }
                    .addOnFailureListener {
                        Log.e("Room", "ルーム作成失敗", it)
                    }
            }
    }
    private fun loadOpponentUid() {

        if (joinRoomCode.isEmpty()) {
            Log.d("Room", "現在のルームがありません")
            return
        }

        // 以前のルーム監視を解除
        roomListener?.remove()
        roomListener = null

        val myUid = auth.currentUser!!.uid

        roomListener =
            db.collection("rooms")
                .document(joinRoomCode)
                .addSnapshotListener { document, error ->

                    Log.d(
                        "Grid",
                        "相手グリッドSnapshot受信 document=$document"
                    )

                    if (error != null) {
                        Log.e(
                            "Room",
                            "ルーム監視失敗",
                            error
                        )
                        return@addSnapshotListener
                    }

                    if (document == null || !document.exists()) {
                        Log.d(
                            "Room",
                            "ルームが見つかりません コード=$joinRoomCode"
                        )
                        return@addSnapshotListener
                    }

                    val hostUid = document.getString("hostUid")
                    val guestUid = document.getString("guestUid")

                    Log.d("Room", "myUid=$myUid")
                    Log.d("Room", "hostUid=$hostUid")
                    Log.d("Room", "guestUid=$guestUid")

                    if (hostUid == myUid) {
                        opponentUid = guestUid
                    } else {
                        opponentUid = hostUid
                    }

                    Log.d(
                        "Room",
                        "相手UID=$opponentUid"
                    )

                    // 相手がまだ参加していない場合
                    if (opponentUid == null) {
                        Log.d(
                            "Room",
                            "まだ相手が参加していません"
                        )
                        return@addSnapshotListener
                    }

                    loadOpponentRoute()
                    loadOpponentGrids()
                }
    }
    private fun loadOpponentGrids() {

        Log.d(
            "Grid",
            "loadOpponentGrids開始 opponentUid=$opponentUid room=$joinRoomCode"
        )

        if (joinRoomCode.isEmpty()) {
            Log.d("Grid", "現在のルームがありません")
            return
        }

        if (opponentUid == null) {
            Log.d("Grid", "相手UIDがありません")
            return
        }
        opponentGridListener =
        db.collection("rooms")
            .document(joinRoomCode)
            .collection("grids")
            .document(opponentUid!!)
            .addSnapshotListener { document, error ->

                if (error != null) {
                    Log.e(
                        "Grid",
                        "相手の取得マス監視失敗",
                        error
                    )
                    return@addSnapshotListener
                }

                opponentGrids.clear()

                if (document == null || !document.exists()) {
                    Log.d(
                        "Grid",
                        "相手の取得マスがありません"
                    )

                    drawOpponentGrid()
                    return@addSnapshotListener
                }

                val grids =
                    document.get("grids") as? List<Map<String, Any>>

                if (grids != null) {

                    for (grid in grids) {

                        val row =
                            (grid["row"] as? Long)?.toInt()

                        val col =
                            (grid["col"] as? Long)?.toInt()

                        if (row != null && col != null) {

                            opponentGrids.add(
                                Pair(row, col)
                            )
                        }
                    }
                }

                Log.d(
                    "Grid",
                    "相手の取得マスを更新しました: ${opponentGrids.size}マス"
                )

                drawOpponentGrid()
            }
    }
    private fun loadOpponentRoute() {

        if (opponentUid == null) {
            Log.d("Route", "相手UIDがありません")
            return
        }

        if (joinRoomCode.isEmpty()) {
            Log.d("Route", "現在のルームがありません")
            return
        }
        opponentRouteListener =
        db.collection("rooms")
            .document(joinRoomCode)
            .collection("routes")
            .document(opponentUid!!)
            .collection("walks")
            .orderBy("createdAt", Query.Direction.ASCENDING)
            .addSnapshotListener { result, error ->

                if (error != null) {
                    Log.e("Route", "相手のwalk監視失敗", error)
                    return@addSnapshotListener
                }

                if (result == null || result.isEmpty) {
                    Log.d("Route", "相手の軌跡がありません")
                    return@addSnapshotListener
                }

                val features = mutableListOf<Feature>()

                // walkを1件ずつ処理
                for (document in result.documents) {

                    Log.d(
                        "Route",
                        "相手のwalkを取得しました ID=${document.id}"
                    )

                    val pointsData =
                        document.get("points") as? List<Map<String, Any>>

                    if (pointsData == null) {
                        continue
                    }

                    val walkPoints = pointsData.mapNotNull { pointData ->

                        val latitude = pointData["latitude"] as? Double
                        val longitude = pointData["longitude"] as? Double

                        if (latitude != null && longitude != null) {
                            Point.fromLngLat(longitude, latitude)
                        } else {
                            null
                        }
                    }

                    if (walkPoints.size >= 2) {

                        val lineString =
                            LineString.fromLngLats(walkPoints)

                        features.add(
                            Feature.fromGeometry(lineString)
                        )
                    }
                }

                opponentRouteSource?.featureCollection(
                    FeatureCollection.fromFeatures(features)
                )
            }
    }
    private fun loadMyRoute() {

        if (joinRoomCode.isEmpty()) {
            Log.d("Route", "現在のルームがありません")
            return
        }

        val myUid = auth.currentUser!!.uid

        // 以前のルームの監視を解除
        myRouteListener?.remove()
        myRouteListener = null

        // 以前のルームの軌跡を消す
        myPastFeatures.clear()
        routePoints.clear()

        drawRoute()

        myRouteListener =
            db.collection("rooms")
                .document(joinRoomCode)
                .collection("routes")
                .document(myUid)
                .collection("walks")
                .orderBy("createdAt", Query.Direction.ASCENDING)
                .addSnapshotListener { result, error ->

                    if (error != null) {
                        Log.e(
                            "Route",
                            "自分のwalk監視失敗",
                            error
                        )
                        return@addSnapshotListener
                    }

                    // まず現在のルームのデータだけにする
                    myPastFeatures.clear()

                    if (result == null || result.isEmpty) {

                        Log.d(
                            "Route",
                            "現在のルームに自分の軌跡がありません"
                        )

                        drawRoute()
                        return@addSnapshotListener
                    }

                    for (document in result.documents) {

                        val pointsData =
                            document.get("points")
                                    as? List<Map<String, Any>>
                                ?: continue

                        val walkPoints =
                            pointsData.mapNotNull { pointData ->

                                val latitude =
                                    pointData["latitude"] as? Double

                                val longitude =
                                    pointData["longitude"] as? Double

                                if (
                                    latitude != null &&
                                    longitude != null
                                ) {
                                    Point.fromLngLat(
                                        longitude,
                                        latitude
                                    )
                                } else {
                                    null
                                }
                            }

                        if (walkPoints.size >= 2) {

                            myPastFeatures.add(
                                Feature.fromGeometry(
                                    LineString.fromLngLats(
                                        walkPoints
                                    )
                                )
                            )
                        }
                    }

                    Log.d(
                        "Route",
                        "自分の軌跡表示完了 件数=${myPastFeatures.size}"
                    )

                    drawRoute()
                }
    }
    private fun findRoom() {
        if (joinRoomCode.isEmpty()) {
            Log.d("Room", "ルームコードが入力されていません")
            return
        }

        val uid = auth.currentUser!!.uid

        db.collection("rooms")
            .document(joinRoomCode)
            .get()
            .addOnSuccessListener { document ->

                if (document.exists()) {

                    val roomData: Map<String, Any> = hashMapOf(
                        "guestUid" to uid,
                        "status" to "matched"
                    )

                    db.collection("rooms")
                        .document(joinRoomCode)
                        .update(roomData)
                        .addOnSuccessListener {
                            Log.d(
                                "Room",
                                "ルーム参加成功 コード=$joinRoomCode"
                            )
                            // 以前のルームのリスナーを解除
                            myRouteListener?.remove()
                            myRouteListener = null

                            myGridListener?.remove()
                            myGridListener = null

                            opponentRouteListener?.remove()
                            opponentRouteListener = null

                            opponentGridListener?.remove()
                            opponentGridListener = null

                            roomListener?.remove()
                            roomListener = null

// 以前のルームのデータを画面から消す
                            routePoints.clear()
                            myPastFeatures.clear()
                            ownedGrids.clear()
                            opponentGrids.clear()
                            gameFinished = false
                            gameResult = null

                            drawRoute()
                            drawOwnedGrid()
                            drawOpponentGrid()
                            opponentRouteSource?.featureCollection(
                                FeatureCollection.fromFeatures(emptyList())
                            )
                            loadMyRoute()
                            loadOpponentUid()
                            loadGameArea()
                            db.collection("users")
                                .document(auth.currentUser!!.uid)
                                .update("currentRoom", joinRoomCode)
                                .addOnSuccessListener {
                                    Log.d("Firestore", "currentRoom更新成功")
                                }
                                .addOnFailureListener {
                                    Log.e("Firestore", "currentRoom更新失敗", it)
                                }
                        }
                        .addOnFailureListener {
                            Log.e(
                                "Room",
                                "ルーム参加失敗",
                                it
                            )
                        }

                } else {
                    Log.d(
                        "Room",
                        "ルームが見つかりません コード=$joinRoomCode"
                    )
                }
            }
            .addOnFailureListener {
                Log.e("Room", "ルーム検索失敗", it)
            }
    }
    private fun loadGameArea() {

        if (joinRoomCode.isEmpty()) {
            Log.d("GameArea", "現在のルームがありません")
            return
        }

        db.collection("rooms")
            .document(joinRoomCode)
            .get()
            .addOnSuccessListener { document ->

                if (!document.exists()) {
                    Log.d("GameArea", "ルームが見つかりません")
                    return@addOnSuccessListener
                }

                gameCenterLat = document.getDouble("centerLat")
                gameCenterLng = document.getDouble("centerLng")
                gameRadius = document.getDouble("radius") ?: 300.0
                gameStartTime = document.getLong("startTime")
                gameEndTime = document.getLong("endTime")
                startRemainingTimeDisplay()
                scheduleGameEnd()

                Log.d(
                    "GameArea",
                    "範囲取得 center=($gameCenterLat, $gameCenterLng) radius=$gameRadius"
                )
                Log.d("GameArea", "areaSource = $areaSource")
                drawGameArea()
                drawGrid()
                drawOpponentGrid()
                loadOwnedGrids()
            }
            .addOnFailureListener {
                Log.e("GameArea", "範囲取得失敗", it)
            }
    }

    private fun loadOwnedGrids() {

        if (joinRoomCode.isEmpty()) {
            Log.d("Grid", "現在のルームがありません")
            return
        }

        val uid = auth.currentUser?.uid ?: return

        // 以前の監視を解除
        myGridListener?.remove()
        myGridListener = null

        myGridListener =
            db.collection("rooms")
                .document(joinRoomCode)
                .collection("grids")
                .document(uid)
                .addSnapshotListener { document, error ->

                    if (error != null) {
                        Log.e(
                            "Grid",
                            "自分の取得マス監視失敗",
                            error
                        )
                        return@addSnapshotListener
                    }

                    ownedGrids.clear()

                    if (document == null || !document.exists()) {
                        Log.d(
                            "Grid",
                            "取得済みマスの保存データがありません"
                        )

                        drawOwnedGrid()
                        return@addSnapshotListener
                    }

                    val grids =
                        document.get("grids") as? List<Map<String, Any>>

                    if (grids != null) {

                        for (grid in grids) {

                            val row =
                                (grid["row"] as? Long)?.toInt()

                            val col =
                                (grid["col"] as? Long)?.toInt()

                            if (row != null && col != null) {
                                ownedGrids.add(
                                    Pair(row, col)
                                )
                            }
                        }
                    }

                    Log.d(
                        "Grid",
                        "取得済みマスを更新しました: ${ownedGrids.size}マス"
                    )

                    drawOwnedGrid()
                }
    }
    private fun checkWinner() {
        if (joinRoomCode.isEmpty()) {
            Log.d("Game", "ルームコードがありません")
            return
        }

        val roomCode = joinRoomCode

        Log.d("Game", "勝敗判定のFirestore取得開始")

        db.collection("rooms")
            .document(roomCode)
            .collection("grids")
            .get()
            .addOnSuccessListener { result ->

                Log.d("Game", "勝敗判定のFirestore取得完了")

                var myGridCount = 0
                var opponentGridCount = 0

                for (document in result.documents) {
                    val uid = document.getString("uid")
                    val grids = document.get("grids") as? List<*>
                    val count = grids?.size ?: 0

                    if (uid == auth.currentUser?.uid) {
                        myGridCount = count
                    } else if (uid == opponentUid) {
                        opponentGridCount = count
                    }
                }

                Log.d("Game", "自分のグリッド数=$myGridCount")
                Log.d("Game", "相手のグリッド数=$opponentGridCount")

                when {
                    myGridCount > opponentGridCount -> {
                        Log.d("Game", "勝利")
                        gameResult = "勝利"
                    }

                    myGridCount < opponentGridCount -> {
                        Log.d("Game", "敗北")
                        gameResult = "敗北"
                    }

                    else -> {
                        Log.d("Game", "引き分け")
                        gameResult = "引き分け"
                    }
                }
            }
            .addOnFailureListener { e ->
                Log.e("Game", "勝敗判定に失敗しました", e)
            }
    }
}

@Composable
fun MapScreen(
    onMapViewCreated: (MapView) -> Unit,
    onRouteSourceCreated: (GeoJsonSource) -> Unit,
    onAreaSourceCreated: (GeoJsonSource) -> Unit,
    onGridSourceCreated: (GeoJsonSource) -> Unit,
    onOwnedGridSourceCreated: (GeoJsonSource) -> Unit,
    onOpponentGridSourceCreated: (GeoJsonSource) -> Unit,
    onOpponentRouteSourceCreated: (GeoJsonSource) -> Unit,
    onStartClick: () -> Unit,
    onStopClick: () -> Unit,
    onCreateRoomClick: () -> Unit,
    onJoinRoomClick: () -> Unit,
    roomCode: String?,
    joinRoomCode: String,
    onJoinRoomCodeChange: (String) -> Unit,
    gameResult: String?,
    remainingTime: String?
) {
    Box(
        modifier = Modifier.fillMaxSize()
    ) {
        // 地図表示
        AndroidView(
            factory = { context ->
                MapView(context).also { mapView ->

                    mapView.location.updateSettings {
                        enabled = true
                    }
                    Log.d("MapInit", "loadStyle開始")

                    mapView.mapboxMap.loadStyle(
                        style(Style.STANDARD) {

                            val source = geoJsonSource("route-source") {
                                featureCollection(
                                    FeatureCollection.fromFeatures(emptyList())
                                )
                            }

                            val gameAreaSource = geoJsonSource("game-area-source") {
                                featureCollection(
                                    FeatureCollection.fromFeatures(emptyList())
                                )
                            }
                            val areaSource = geoJsonSource("area-source") {
                                featureCollection(
                                    FeatureCollection.fromFeatures(emptyList())
                                )
                            }

                            +areaSource

                            val gridSource = geoJsonSource("grid-source") {
                                featureCollection(
                                    FeatureCollection.fromFeatures(emptyList())
                                )
                            }

                            +gridSource


                            val ownedGridSource = geoJsonSource("owned-grid-source") {
                                featureCollection(
                                    FeatureCollection.fromFeatures(emptyList())
                                )
                            }
                            val opponentGridSource = geoJsonSource("opponent-grid-source") {
                                featureCollection(
                                    FeatureCollection.fromFeatures(emptyList())
                                )
                            }

                            +opponentGridSource

                            Log.d(
                                "MapInit",
                                "opponentGridSource登録確認 source=${opponentGridSource}"
                            )

                            Log.d("MapInit", "opponentGridSource作成・登録完了１")

                            onOpponentGridSourceCreated(opponentGridSource)

                            +fillLayer(
                                "opponent-grid-layer",
                                "opponent-grid-source"
                            ) {
                                fillColor("#0000FF")
                                fillOpacity(0.5)
                            }

                            Log.d(
                                "MapInit",
                                "opponentGridSource登録確認 source=${opponentGridSource}"
                            )
                            Log.d("MapInit", "opponentGridSource作成・登録完了２")
                            onOpponentGridSourceCreated(opponentGridSource)

                            +ownedGridSource

                            Log.d("MapInit", "ownedGridSource作成・登録完了１")

                            onOwnedGridSourceCreated(ownedGridSource)

                            +fillLayer(
                                "owned-grid-layer",
                                "owned-grid-source"
                            ) {
                                fillColor("#FF0000")
                                fillOpacity(0.5)
                            }
                            Log.d("MapInit", "ownedGridSource作成・登録完了２")
                            onOwnedGridSourceCreated(ownedGridSource)

                            onGridSourceCreated(gridSource)

                            +lineLayer(
                                "grid-layer",
                                "grid-source"
                            ) {
                                lineColor("#666666")
                                lineWidth(1.5)
                            }

                            onAreaSourceCreated(areaSource)
                            +fillLayer(
                                "area-layer",
                                "area-source"
                            ) {
                                fillColor("#44AAFF")
                                fillOpacity(0.3)
                            }

                            +gameAreaSource

                            +fillLayer(
                                "game-area-layer",
                                "game-area-source"
                            ) {
                                fillColor("#44AAFF")
                                fillOpacity(0.3)
                            }

                            +source

                            +lineLayer(
                                "route-layer",
                                "route-source"
                            ) {
                                lineColor("#FF0000")
                                lineWidth(3.0)
                                lineCap(LineCap.ROUND)
                                lineJoin(LineJoin.ROUND)
                            }

                            onRouteSourceCreated(source)

                            val opponentSource = geoJsonSource("opponent-route-source") {
                                featureCollection(
                                    FeatureCollection.fromFeatures(emptyList())
                                )
                            }

                            +opponentSource

                            +lineLayer(
                                "opponent-route-layer",
                                "opponent-route-source"
                            ) {
                                lineColor("#0000FF")
                                lineWidth(3.0)
                                lineCap(LineCap.ROUND)
                                lineJoin(LineJoin.ROUND)
                            }

                            onOpponentRouteSourceCreated(opponentSource)
                        }
                    )
                    {
                        Log.d("MapInit", "loadStyle完了")
                    }

                    onMapViewCreated(mapView)
                }
            },
            modifier = Modifier.fillMaxSize()
        )
        remainingTime?.let {
            Text(
                text = "残り時間 $it",
                fontSize = 24.sp,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 40.dp)
            )
        }
        gameResult?.let {
            Text(
                text = it,
                fontSize = 40.sp,
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(bottom = 100.dp)
            )
        }

        // スタート・ストップボタン（下部中央に配置）
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 30.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Button(
                onClick = onStartClick,
                modifier = Modifier.padding(bottom = 8.dp)
            ) {
                Text("スタート")
            }

            Button(
                onClick = onCreateRoomClick,
                modifier = Modifier.padding(top = 8.dp)
            ) {
                Text("ルーム作成")
            }


            roomCode?.let {
                Text(
                    text = "ルームコード：$it",
                    modifier = Modifier.padding(top = 8.dp)
                )
            }

            OutlinedTextField(
                value = joinRoomCode,
                onValueChange = onJoinRoomCodeChange,
                label = {
                    Text("ルームコード")
                },
                singleLine = true
            )

            Button(
                onClick = onJoinRoomClick,
                modifier = Modifier.padding(top = 8.dp)
            ) {
                Text("ルーム参加")
            }
        }

    }

}