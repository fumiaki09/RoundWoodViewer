package com.ysight.viewer_test

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.ysight.a3dviewer.api.PointCloudViewerScreen
import com.ysight.a3dviewer.loader.PointCloudLoader
import com.ysight.a3dviewer.model.PointCloud
import com.ysight.viewer_test.ui.theme.FieldScope3DTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    private val pointCloudLoader = PointCloudLoader()


    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val scope = rememberCoroutineScope()
            FieldScope3DTheme {
                val pointCloudState = remember { mutableStateOf<PointCloud?>(null) }
                var loadingProgress by remember { mutableStateOf<Int?>(null) }
                var pointCloudFileName by remember {mutableStateOf<String>("color.ply")}

                val context = LocalContext.current
                LaunchedEffect(Unit) {
                    val progressFlow = MutableStateFlow(0)
                    loadingProgress = 0

                    val progressJob = launch {
                        progressFlow.collect { loadingProgress = it }
                    }
                    val filename = "scan1_20251220_131916.pcd"
                    val pointCloud = withContext(Dispatchers.IO) {
                        runCatching {
                            assets.open(filename).use { inputStream ->
                                pointCloudLoader.loadWithProgress(filename, inputStream) { progress ->
                                    progressFlow.value = progress
                                }
                            }
                        }.onFailure { e ->
                            android.util.Log.e("MainActivity", "PCDファイル読み込みエラー: $filename", e)
                        }.getOrNull()
                    }

                    pointCloudState.value = pointCloud
                    loadingProgress = null
                    progressJob.cancelAndJoin()
                }

                Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                    Box(
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        PointCloudViewerScreen(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(innerPadding),
                            pointCloud = pointCloudState.value,
                            loadingProgress = loadingProgress,
                        )
                        PcdFilePicker { uri, fileName ->
                            scope.launch {
                                println("start scope ${fileName}")
                                val pointCloud = withContext(Dispatchers.IO) {
                                    runCatching {
                                        // ContentResolverを使ってストリームを開く
                                        println("start contentResolver ${fileName}")
                                        context.contentResolver.openInputStream(uri).use { inputStream ->
                                            if(inputStream != null){
                                                println("start load ${fileName}")
                                                pointCloudLoader.loadWithProgress(fileName, inputStream) { progress ->
                                                    println("progress ${progress}")
        //                                            progressFlow.value = progress
                                                }
                                            } else {
                                                null
                                            }
                                            // 既存のローダーに渡す（filenameは表示用などの任意の値）
                                        }
                                    }.getOrNull()
                                }
                                pointCloudState.value = pointCloud
                            }
                        }
                    }

                }
            }
        }
    }
}