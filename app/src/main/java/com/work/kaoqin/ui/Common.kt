package com.work.kaoqin.ui

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.work.kaoqin.App
import com.work.kaoqin.R
import com.work.kaoqin.core.Status
import java.io.File

fun Activity.app(): App = application as App

fun dp(v: Int): Int = (android.content.res.Resources.getSystem().displayMetrics.density * v + 0.5f).toInt()

data class StatusStyle(val fg: Int, val bg: Int, val outline: Boolean = false)

fun statusStyle(status: String): StatusStyle = when (status) {
    Status.NORMAL -> StatusStyle(0xFF15803D.toInt(), 0xFFE4F5EA.toInt())
    Status.LATE, Status.EARLY, Status.LATE_EARLY -> StatusStyle(0xFFB45309.toInt(), 0xFFFDEED4.toInt())
    Status.MISSING -> StatusStyle(0xFFB45309.toInt(), 0xFFFFF1D6.toInt())
    Status.ABSENT -> StatusStyle(0xFFDC2626.toInt(), 0xFFFDE8E8.toInt())
    Status.ABSENT_FULL -> StatusStyle(0xFFFFFFFF.toInt(), 0xFFEF4444.toInt())
    Status.ABSENT_HALF -> StatusStyle(0xFFDC2626.toInt(), 0xFFFFFFFF.toInt(), true)
    Status.EXPLAINED -> StatusStyle(0xFF475569.toInt(), 0xFFE6EAF1.toInt())
    Status.EXPLAINED_HALF -> StatusStyle(0xFF475569.toInt(), 0xFFFFFFFF.toInt(), true)
    Status.REST -> StatusStyle(0xFF94A3B8.toInt(), 0xFFF1F5F9.toInt())
    Status.REST_WORK -> StatusStyle(0xFF6D28D9.toInt(), 0xFFEFE8FD.toInt())
    Status.ONGOING -> StatusStyle(0xFF2563EB.toInt(), 0xFFE8F0FE.toInt())
    else -> StatusStyle(0xFF64748B.toInt(), 0xFFEEF2F7.toInt())
}

/** 请假 / 缺勤说明类型对应的标签配色 */
fun reasonStyle(reason: String): StatusStyle = when {
    reason.contains("病假") -> StatusStyle(0xFFDC2626.toInt(), 0xFFFDE8E8.toInt())
    reason.contains("事假") -> StatusStyle(0xFFB45309.toInt(), 0xFFFDEED4.toInt())
    reason.contains("年假") -> StatusStyle(0xFF15803D.toInt(), 0xFFE4F5EA.toInt())
    reason.contains("调休") -> StatusStyle(0xFF6D28D9.toInt(), 0xFFEFE8FD.toInt())
    reason.contains("公差") -> StatusStyle(0xFF2563EB.toInt(), 0xFFE8F0FE.toInt())
    else -> StatusStyle(0xFF475569.toInt(), 0xFFE6EAF1.toInt())
}

/** 全天 / 半天范围标签的配色：全天蓝色、半天橙色，统计明细各页统一使用 */
fun scopeStyle(isFullScope: Boolean): StatusStyle =
    if (isFullScope) StatusStyle(0xFF2563EB.toInt(), 0xFFE8F0FE.toInt())
    else StatusStyle(0xFFB45309.toInt(), 0xFFFDEED4.toInt())

fun roundedBg(color: Int, radiusDp: Float, strokeColor: Int? = null, strokeWidthDp: Float = 0f): GradientDrawable {
    val density = android.content.res.Resources.getSystem().displayMetrics.density
    val g = GradientDrawable()
    g.shape = GradientDrawable.RECTANGLE
    g.setColor(color)
    g.cornerRadius = radiusDp * density
    if (strokeColor != null) g.setStroke((strokeWidthDp * density + 0.5f).toInt(), strokeColor)
    return g
}

/** 沉浸式：根布局自动避让状态栏 / 导航栏；浅色页面用深色图标。 */
fun applyEdgeToEdge(root: View, lightIcons: Boolean = true) {
    val act = root.context as? Activity ?: return
    val pl = root.paddingLeft
    val pt = root.paddingTop
    val pr = root.paddingRight
    val pb = root.paddingBottom
    ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
        val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
        v.setPadding(pl + bars.left, pt + bars.top, pr + bars.right, pb + bars.bottom)
        insets
    }
    WindowInsetsControllerCompat(act.window, act.window.decorView).apply {
        isAppearanceLightStatusBars = lightIcons
        isAppearanceLightNavigationBars = lightIcons
    }
}

fun decodeBitmap(path: String, maxDim: Int): Bitmap? {
    val f = File(path)
    if (!f.exists()) return null
    return try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= maxDim || bounds.outHeight / (sample * 2) >= maxDim) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        BitmapFactory.decodeFile(path, opts)
    } catch (_: Exception) {
        null
    }
}

/**
 * 打卡记录左侧缩略图：
 * - 有照片：显示照片，可点击放大查看；
 * - 没有照片（未开启拍照、拍照失败、旧记录无图）：显示浅绿底绿色对号，不再留空白。
 */
fun bindPunchThumb(img: ImageView, photo: String?, onClick: ((String) -> Unit)? = null) {
    val bmp = if (!photo.isNullOrBlank()) decodeBitmap(photo, 200) else null
    if (bmp != null && photo != null) {
        img.setPadding(0, 0, 0, 0)
        img.scaleType = ImageView.ScaleType.CENTER_CROP
        img.setBackgroundResource(R.drawable.bg_thumb)
        img.clipToOutline = true
        img.setImageBitmap(bmp)
        if (onClick != null) {
            img.isClickable = true
            img.setOnClickListener { onClick(photo) }
        } else {
            img.isClickable = false
            img.setOnClickListener(null)
        }
    } else {
        img.setPadding(dp(10), dp(10), dp(10), dp(10))
        img.scaleType = ImageView.ScaleType.FIT_CENTER
        img.setBackground(roundedBg(0xFFDCFCE7.toInt(), 12f))
        img.clipToOutline = true
        img.setImageResource(R.drawable.ic_check_green)
        img.isClickable = false
        img.setOnClickListener(null)
    }
}

/** 该时段还没有任何打卡记录时的占位：浅灰空格，避免和“已打卡但没有照片”的绿色对号混淆。 */
fun bindEmptySlotThumb(img: ImageView) {
    img.setPadding(0, 0, 0, 0)
    img.scaleType = ImageView.ScaleType.CENTER_CROP
    img.setBackground(roundedBg(0xFFEEF2F7.toInt(), 12f))
    img.clipToOutline = true
    img.setImageDrawable(null)
    img.isClickable = false
    img.setOnClickListener(null)
}

/**
 * 全屏放大查看打卡照片：照片本身分辨率很低（约 160px），这里强行拉伸到屏幕大小，
 * 宁可模糊也要看得大、看得清；点击任意位置关闭。
 */
fun showFullscreenPhoto(ctx: Context, path: String): Boolean {
    val bmp = decodeBitmap(path, 720) ?: return false
    try {
        val dm = ctx.resources.displayMetrics
        val target = maxOf(dm.widthPixels, dm.heightPixels, 800)
        val longSide = maxOf(bmp.width, bmp.height)
        val big = if (longSide > 0 && longSide < target) {
            val scale = target.toFloat() / longSide
            Bitmap.createScaledBitmap(
                bmp,
                maxOf(1, (bmp.width * scale).toInt()),
                maxOf(1, (bmp.height * scale).toInt()),
                true
            )
        } else bmp

        val dialog = Dialog(ctx, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
        val root = FrameLayout(ctx)
        root.setBackgroundColor(0xFF000000.toInt())

        val iv = ImageView(ctx)
        iv.scaleType = ImageView.ScaleType.FIT_CENTER
        iv.setImageBitmap(big)
        root.addView(iv, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        val hint = TextView(ctx)
        hint.text = "打卡照片 · 点击任意位置关闭"
        hint.setTextColor(0xCCFFFFFF.toInt())
        hint.textSize = 12f
        hint.gravity = Gravity.CENTER
        hint.setPadding(0, dp(28), 0, dp(14))
        root.addView(
            hint,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM)
        )

        root.setOnClickListener { dialog.dismiss() }
        dialog.setContentView(root)
        dialog.window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        dialog.show()
        return true
    } catch (_: Exception) {
        return false
    }
}