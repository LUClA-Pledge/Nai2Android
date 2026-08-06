package cn.sta1n.nai2android

import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.viewmodel.compose.viewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // 统一 edge-to-edge：IME insets 派发给 Compose，由各页面 imePadding() 单一补偿
        enableEdgeToEdge()
        // API 30+ 显式禁止系统缩放窗口：部分 ROM 在 edge-to-edge 下仍会按 adjustResize
        // 缩放窗口，与 imePadding() 叠加形成“窗口缩放 + inset”双重上推，键盘上方出现
        // 大片空白。改为 adjustNothing 后窗口不缩放，键盘空间完全由 Compose insets 处理。
        // API < 30 仍依赖 manifest 的 adjustResize（androidx 在低版本需要它派发 IME insets）。
        if (Build.VERSION.SDK_INT >= 30) {
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING)
        }
        setContent {
            Nai2Theme {
                NaiApp(viewModel = viewModel())
            }
        }
    }
}
