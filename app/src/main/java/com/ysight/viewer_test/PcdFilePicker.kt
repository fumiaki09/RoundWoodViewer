package com.ysight.viewer_test

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

@Composable
fun PcdFilePicker(
    modifier: Modifier = Modifier,
    onFilePicked: (Uri, String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    // ファイルピッカーのランチャー設定
    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? -> //選択後にこのブロックが呼び出される
        uri?.let {
            var fileName = ""

            // 1. ContentResolverを使って正しいファイル名を取得
            val cursor = context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null
            )

            cursor?.use {
                if (it.moveToFirst()) {
                    val nameIndex = it.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (nameIndex >= 0) {
                        fileName = it.getString(nameIndex)
                    }
                }
            }

            // .pcdファイルかどうかをチェック
            val extension = fileName.substringAfterLast('.', "").lowercase()
            if (extension in setOf("pcd", "ply", "las")) {
                onFilePicked(uri, fileName)
            } else {
                println("エラー: 対応していないファイル形式です: $fileName")
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp),
        contentAlignment = Alignment.BottomEnd
    ) {
        Button(
            onClick = {
                launcher.launch(arrayOf("*/*"))
            }
        ) {
            Text(text = "PCDファイルを選択")
        }
    }
}