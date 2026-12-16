package cn.mycac.cnsync.overlay

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.PixelFormat
import android.graphics.Rect
import android.os.Build
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

/** 悬浮窗口的公共参数：不抢焦点、透明底、左上角定位。 */
private fun overlayParams(width: Int, height: Int, extraFlags: Int = 0) = WindowManager.LayoutParams(
    width,
    height,
    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or extraFlags,
    PixelFormat.TRANSLUCENT,
).apply { gravity = Gravity.TOP or Gravity.START }

/**
 * 把生命周期与状态保存宿主挂到悬浮窗口的根视图，再放入 Compose 内容。
 *
 * Compose 在窗口根视图上创建重组器并从根视图查找宿主，只挂在子视图上会在添加窗口时崩溃。
 */
private fun FrameLayout.hostCompose(owner: Any, content: @Composable () -> Unit) {
    setViewTreeLifecycleOwner(owner as LifecycleOwner)
    setViewTreeSavedStateRegistryOwner(owner as SavedStateRegistryOwner)
    addView(ComposeView(context).apply { setContent(content) })
}

/** 当前屏幕尺寸（随横竖屏变化）。 */
fun screenBounds(context: Context, windowManager: WindowManager): Rect =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        windowManager.currentWindowMetrics.bounds
    } else {
        val metrics = context.resources.displayMetrics
        Rect(0, 0, metrics.widthPixels, metrics.heightPixels)
    }

/**
 * 接管全部触摸的容器：移动超过系统阈值视为拖动，否则视为点按。
 *
 * 使用屏幕坐标计算位移，窗口跟随手指移动时不会抖动。
 */
@SuppressLint("ViewConstructor")
private class DragFrame(
    context: Context,
    private val onPress: () -> Unit,
    private val onTap: () -> Unit,
    private val onDrag: (dx: Int, dy: Int) -> Unit,
    private val onRelease: () -> Unit,
) : FrameLayout(context) {

    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f
    private var lastX = 0f
    private var lastY = 0f
    private var dragging = false

    /** 子视图不处理触摸。 */
    override fun onInterceptTouchEvent(event: MotionEvent): Boolean = true

    /** 区分点按与拖动。 */
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                onPress()
                downX = event.rawX
                downY = event.rawY
                lastX = downX
                lastY = downY
                dragging = false
            }
            MotionEvent.ACTION_MOVE -> {
                if (!dragging && hypot(event.rawX - downX, event.rawY - downY) > slop) dragging = true
                if (dragging) onDrag((event.rawX - lastX).roundToInt(), (event.rawY - lastY).roundToInt())
                lastX = event.rawX
                lastY = event.rawY
            }
            MotionEvent.ACTION_UP -> if (dragging) onRelease() else onTap()
            MotionEvent.ACTION_CANCEL -> if (dragging) onRelease()
        }
        return true
    }
}

/**
 * 悬浮按钮窗口：可拖动，松手贴到最近的左右边缘；无操作一段时间后自动收起到边缘只露出一半。
 *
 * 位置以窗口左上角的屏幕像素表示，窗口含按钮四周的光晕留白。
 * 自动收起前询问 onIdle，返回 false 时（如正在提取或显示结果）保持展开。
 */
class FabWindow(
    private val context: Context,
    private val windowManager: WindowManager,
    owner: Any,
    private val onTap: () -> Unit,
    private val onMoved: (x: Int, y: Int) -> Unit,
    private val onIdle: () -> Boolean,
    content: @Composable () -> Unit,
) {
    private val density = context.resources.displayMetrics.density
    private val glow = (FabGlow.value * density).roundToInt()
    private val margin = (8 * density).roundToInt()
    private var buttonSize = (42 * density).roundToInt()
    private val params = overlayParams(buttonSize + glow * 2, buttonSize + glow * 2)
    private var animator: ValueAnimator? = null
    private var opacity = 1f

    /** 是否收起在边缘。 */
    var collapsed = false
        private set

    private val root = DragFrame(context, ::cancelAutoCollapse, ::handleTap, ::drag, ::release).apply {
        hostCompose(owner, content)
    }

    private val autoCollapse = Runnable { if (!collapsed && onIdle()) collapse() }

    /** 添加到屏幕，位置为负时放到右上角。 */
    fun show(x: Int, y: Int) {
        if (root.isAttachedToWindow) return
        place(x, y)
        windowManager.addView(root, params)
        scheduleAutoCollapse()
    }

    /** 从屏幕移除。 */
    fun remove() {
        cancelAutoCollapse()
        animator?.cancel()
        if (root.isAttachedToWindow) windowManager.removeViewImmediate(root)
    }

    /** 重新开始无操作计时，到时自动收起到边缘。 */
    fun scheduleAutoCollapse() {
        cancelAutoCollapse()
        if (!collapsed) root.postDelayed(autoCollapse, AUTO_COLLAPSE_MS)
    }

    private fun cancelAutoCollapse() {
        root.removeCallbacks(autoCollapse)
    }

    /** 修改按钮尺寸（dp）。 */
    fun setSize(sizeDp: Int) {
        val size = (sizeDp * density).roundToInt()
        if (size == buttonSize) return
        buttonSize = size
        params.width = size + glow * 2
        params.height = size + glow * 2
        clampAndUpdate()
    }

    /** 修改不透明度（0–1）。 */
    fun setOpacity(value: Float) {
        opacity = value
        params.alpha = if (collapsed) value * 0.6f else value
        update()
    }

    /** 回到右上角。 */
    fun reset() {
        collapsed = false
        place(-1, -1)
        setOpacity(opacity)
    }

    /** 屏幕旋转后重新贴边并限制在屏幕内。 */
    fun onScreenChanged() {
        if (collapsed) collapse() else snap(animate = false)
    }

    /** 收起到最近的边缘，只露出一半按钮。 */
    fun collapse() {
        val screen = screenBounds(context, windowManager)
        val right = params.x + params.width / 2 > screen.width() / 2
        collapsed = true
        val target = if (right) screen.width() - glow - buttonSize / 2 else -glow - buttonSize / 2
        animateTo(target, clampY(params.y, screen))
        setOpacity(opacity)
    }

    /** 按钮在屏幕上的区域，用于放置菜单与浮层。 */
    fun buttonRect(): Rect = Rect(params.x + glow, params.y + glow, params.x + glow + buttonSize, params.y + glow + buttonSize)

    private fun handleTap() {
        if (collapsed) {
            collapsed = false
            setOpacity(opacity)
            snap(animate = true)
        } else {
            onTap()
        }
        scheduleAutoCollapse()
    }

    private fun place(x: Int, y: Int) {
        val screen = screenBounds(context, windowManager)
        if (x < 0 || y < 0) {
            params.x = screen.width() - params.width - margin + glow
            params.y = (24 * density).roundToInt()
        } else {
            params.x = x
            params.y = y
        }
        params.y = clampY(params.y, screen)
    }

    private fun drag(dx: Int, dy: Int) {
        animator?.cancel()
        if (collapsed) {
            collapsed = false
            setOpacity(opacity)
        }
        params.x += dx
        params.y += dy
        update()
    }

    private fun release() {
        snap(animate = true)
        scheduleAutoCollapse()
    }

    /** 贴到最近的左右边缘。 */
    private fun snap(animate: Boolean) {
        val screen = screenBounds(context, windowManager)
        val right = params.x + params.width / 2 > screen.width() / 2
        val targetX = if (right) screen.width() - buttonSize - glow - margin else margin - glow
        val targetY = clampY(params.y, screen)
        if (animate) {
            animateTo(targetX, targetY) { onMoved(targetX, targetY) }
        } else {
            params.x = targetX
            params.y = targetY
            update()
            onMoved(targetX, targetY)
        }
    }

    private fun clampAndUpdate() {
        val screen = screenBounds(context, windowManager)
        params.y = clampY(params.y, screen)
        params.x = params.x.coerceIn(-params.width / 2, screen.width() - params.width / 2)
        update()
    }

    private fun clampY(y: Int, screen: Rect): Int = y.coerceIn(margin - glow, (screen.height() - buttonSize - glow - margin).coerceAtLeast(0))

    private fun animateTo(x: Int, y: Int, end: () -> Unit = {}) {
        animator?.cancel()
        val startX = params.x
        val startY = params.y
        if (abs(startX - x) + abs(startY - y) == 0) {
            end()
            return
        }
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 180
            interpolator = DecelerateInterpolator()
            addUpdateListener {
                val fraction = it.animatedValue as Float
                params.x = (startX + (x - startX) * fraction).roundToInt()
                params.y = (startY + (y - startY) * fraction).roundToInt()
                update()
            }
            doOnEnd(end)
            start()
        }
    }

    private fun update() {
        if (root.isAttachedToWindow) windowManager.updateViewLayout(root, params)
    }

    private companion object {
        /** 无操作多久后自动收起。 */
        const val AUTO_COLLAPSE_MS = 10_000L
    }
}

/** 动画结束回调。 */
private fun ValueAnimator.doOnEnd(action: () -> Unit) {
    addListener(object : android.animation.AnimatorListenerAdapter() {
        override fun onAnimationEnd(animation: android.animation.Animator) = action()
    })
}

/**
 * 菜单与结果浮层窗口：放在悬浮按钮靠屏幕中间的一侧，测量后再定位。
 *
 * 菜单模式下点到窗口外会收到外部触摸并关闭菜单。
 */
class PanelWindow(
    private val context: Context,
    private val windowManager: WindowManager,
    owner: Any,
    private val anchor: () -> Rect,
    private val onOutside: () -> Unit,
    content: @Composable () -> Unit,
) {
    private val density = context.resources.displayMetrics.density
    private val gap = (10 * density).roundToInt()
    private val margin = (8 * density).roundToInt()
    private val params = overlayParams(
        WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
    )

    private val root = object : FrameLayout(context) {
        /** 窗口外的触摸用于关闭菜单。 */
        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(event: MotionEvent): Boolean {
            if (event.actionMasked == MotionEvent.ACTION_OUTSIDE) onOutside()
            return super.onTouchEvent(event)
        }
    }.apply {
        hostCompose(owner, content)
        addOnLayoutChangeListener { view, _, _, _, _, _, _, _, _ -> position(view) }
        visibility = View.INVISIBLE
    }

    /** 显示浮层。 */
    fun show() {
        if (root.isAttachedToWindow) {
            position(root)
            return
        }
        root.visibility = View.INVISIBLE
        params.x = anchor().left
        params.y = anchor().top
        windowManager.addView(root, params)
    }

    /** 关闭浮层。 */
    fun remove() {
        if (root.isAttachedToWindow) windowManager.removeViewImmediate(root)
    }

    /** 按按钮位置与浮层尺寸重新定位。 */
    private fun position(view: View) {
        if (!view.isAttachedToWindow || view.width == 0) return
        val screen = screenBounds(context, windowManager)
        val button = anchor()
        val onRight = button.centerX() > screen.width() / 2
        val x = if (onRight) button.left - gap - view.width else button.right + gap
        val y = button.top.coerceIn(margin, (screen.height() - view.height - margin).coerceAtLeast(margin))
        val clampedX = x.coerceIn(margin, (screen.width() - view.width - margin).coerceAtLeast(margin))
        if (params.x != clampedX || params.y != y) {
            params.x = clampedX
            params.y = y
            windowManager.updateViewLayout(view, params)
        }
        view.visibility = View.VISIBLE
    }
}
