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
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= 30) {
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING)
        }
        setContent {
            val vm: NaiViewModel = viewModel()
            Nai2Theme(
                themeMode = vm.themeMode,
                oledPureBlack = vm.oledPureBlack,
                colorPreset = vm.colorPreset
            ) {
                NaiApp(viewModel = vm)
            }
        }
    }
}
