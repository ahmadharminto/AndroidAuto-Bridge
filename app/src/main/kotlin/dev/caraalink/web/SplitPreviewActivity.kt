package dev.caraalink.web

import android.app.Activity
import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import dev.caraalink.settings.AppSettings
import dev.caraalink.split.AaSide
import dev.caraalink.split.SplitLayout
import dev.caraalink.video.CarScreen
import dev.caraalink.video.CarSplitView

/**
 * Developer tool: the car's split screen on the phone, without the car or Android Auto. Android
 * Auto's side shows the "Open Android Auto" status; dragging, swapping and the web panel are real.
 * A toast stands in for the re-fit Android Auto would get in the car.
 */
class SplitPreviewActivity : Activity() {

    private var view: CarSplitView? = null
    private var fraction = SplitLayout.DEFAULT_AA_FRACTION
    private val refit = Runnable {
        AppSettings.setSplitAaFraction(this, fraction)
        Toast.makeText(this, "Would re-fit Android Auto to ${(fraction * 100).toInt()}%", Toast.LENGTH_SHORT).show()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM)
        fraction = AppSettings.splitAaFraction(this)
        val v = CarSplitView(
            this,
            onOpenAa = { Toast.makeText(this, "Open Android Auto", Toast.LENGTH_SHORT).show() },
            fraction = { fraction },
            side = { AppSettings.splitAaSide(this) },
            onDrag = { fraction = it; window.decorView.removeCallbacks(refit) },
            onDragEnd = { window.decorView.postDelayed(refit, SplitLayout.REFIT_DELAY_MS) },
            onSwap = {
                val side = AppSettings.splitAaSide(this)
                AppSettings.setSplitAaSide(this, if (side == AaSide.LEFT) AaSide.RIGHT else AaSide.LEFT)
            },
        )
        v.setAa(null, CarScreen.CLOSED)
        setContentView(v)
        view = v
    }

    override fun onDestroy() {
        view?.release()
        view = null
        super.onDestroy()
    }
}
