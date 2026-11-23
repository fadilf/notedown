package com.notedown.overlay

import android.accessibilityservice.AccessibilityService
import android.content.ClipData
import android.content.ClipboardManager
import android.content.res.ColorStateList
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.Color
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.util.TypedValue
import android.view.*
import android.widget.*
import com.notedown.R
import com.notedown.domain.DictationState
import com.notedown.data.CleanupProfile
import com.notedown.data.CleanupProfileIcon
import com.notedown.ui.drawableResource
import kotlin.math.ceil

class OverlayManager(private val service: AccessibilityService, private val start: (Rect) -> Unit, private val stop: () -> Unit,
    private val cancel: () -> Unit, private val retry: (String) -> Unit, private val dismiss: () -> Unit,
    private val moved: (Boolean, Float) -> Unit, private val finishWithProfile: (CleanupProfile) -> Unit = {}) {
    private val charcoal = service.getColor(R.color.brand_charcoal)
    private val white = service.getColor(R.color.brand_white)
    private val red = service.getColor(R.color.brand_recording)
    private val control = 0xFF2A2D35.toInt()
    private val mono = service.resources.getFont(R.font.jetbrains_mono)
    private val wm = service.getSystemService(WindowManager::class.java)
    private var view: DraggableOverlayLayout? = null
    private var lastRender: String? = null
    private var params: WindowManager.LayoutParams? = null
    private var dockLeft = false
    private var verticalFraction: Float? = null
    private var lastPosition: Pair<Boolean, Float?>? = null
    private var placement = OverlayPlacement(0, 0, 0, 0)
    private var dragOrigin: Pair<Int, Int>? = null
    private var timer: TextView? = null
    private var moreOpen = false
    private var profilesExpanded = false
    private fun dp(value: Int) = (value * service.resources.displayMetrics.density).toInt()
    fun show(state: DictationState, keyboardTop: Int?, left: Boolean, fraction: Float?, elapsed: Long = 0,
        profiles: List<CleanupProfile> = emptyList()) {
        // The visible capture activity owns startup; accessibility overlays sit above it.
        if (state == DictationState.Starting) { hide(); return }
        // Do not replace a pressed child or reset the window halfway through a gesture.
        if (view?.touching == true) return
        val position = left to fraction
        if (position != lastPosition) {
            dockLeft = left
            verticalFraction = fraction
            lastPosition = position
        }
        placement = safePlacement(keyboardTop)
        timer?.text = elapsedLabel(elapsed)
        if (state !is DictationState.Recording) { moreOpen = false; profilesExpanded = false }
        val signature = "$state/$placement/$position/$profiles/$moreOpen/$profilesExpanded"
        if (lastRender == signature && view != null) return
        lastRender = signature
        val layout = view ?: DraggableOverlayLayout(service).apply {
            onDrag = { dx, dy ->
                val p = params
                if (p != null) {
                    val origin = dragOrigin ?: (p.x to p.y).also { dragOrigin = it }
                    p.x = (origin.first + dx.toInt()).coerceIn(placement.left, placement.maxX(width))
                    p.y = (origin.second + dy.toInt()).coerceIn(placement.top, placement.maxY(height))
                    wm.updateViewLayout(this, p)
                }
            }
            onDrop = { save ->
                params?.let { p ->
                    if (save) {
                        dockLeft = placement.dockLeft(p.x, width)
                        verticalFraction = placement.fraction(p.y, height)
                        moved(dockLeft, verticalFraction!!)
                    }
                    dragOrigin = null
                    place(this)
                }
            }
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            clipChildren = false
            clipToPadding = false
        }.also {
            val p = WindowManager.LayoutParams(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT).apply { gravity = Gravity.TOP or Gravity.LEFT }
            params = p; wm.addView(it, p); view = it
        }
        val idle = state == DictationState.Idle
        layout.alpha = if (idle) 0.75f else 1f
        layout.setPadding(0, 0, 0, 0)
        layout.background = null
        layout.removeAllViews()
        timer = null
        layout.scrollArea = null
        val controls = LinearLayout(service).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            clipChildren = false
            clipToPadding = false
            if (!idle) {
                setPadding(dp(6), dp(6), dp(6), dp(6))
                background = GradientDrawable().apply { setColor(charcoal); cornerRadius = dp(28).toFloat() }
                elevation = dp(8).toFloat()
            }
        }
        layout.addView(controls)
        fun label(text: String): TextView = TextView(service).apply {
            this.text = text; setTextColor(white); setPadding(dp(8),0,dp(8),0)
            controls.addView(this)
        }
        fun button(text: String, description: String = text, click: () -> Unit) {
            controls.addView(Button(service).apply {
                this.text = text; contentDescription = description
                minWidth = dp(48); minimumHeight = dp(48)
                backgroundTintList = ColorStateList.valueOf(white)
                setTextColor(charcoal)
                setOnClickListener { click() }
            })
        }
        val buttonSize = dp(48)
        val gap = dp(6)
        fun iconButton(icon: Int, description: String, fill: Int, endMargin: Int = 0, click: () -> Unit) {
            controls.addView(ImageButton(service).apply {
                setImageResource(icon)
                imageTintList = ColorStateList.valueOf(white)
                setPadding(dp(12), dp(12), dp(12), dp(12))
                background = RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), GradientDrawable().apply {
                    shape = GradientDrawable.OVAL; setColor(fill)
                }, null)
                contentDescription = description
                setOnClickListener { click() }
            }, LinearLayout.LayoutParams(buttonSize, buttonSize).apply { marginEnd = endMargin })
        }
        when (state) {
            DictationState.Idle -> controls.addView(ImageButton(service).apply {
                setImageResource(R.drawable.ic_overlay_notedown)
                imageTintList = null
                setPadding(0, 0, 0, 0)
                scaleType = ImageView.ScaleType.FIT_CENTER
                setBackgroundColor(Color.TRANSPARENT)
                contentDescription = "Start voice dictation"
                setOnClickListener {
                    val location = IntArray(2)
                    layout.getLocationOnScreen(location)
                    start(Rect(location[0], location[1], location[0] + layout.width, location[1] + layout.height))
                }
            }, LinearLayout.LayoutParams(dp(52), dp(52)))
            DictationState.Starting -> Unit
            is DictationState.Recording -> {
                controls.contentDescription = "Recording controls"
                val hasProfiles = profiles.isNotEmpty()
                val iconCount = if (hasProfiles) 3 else 2
                val availableWidth = (placement.right - placement.left).coerceAtLeast(1)
                val timerSpace = (availableWidth - controls.paddingLeft - controls.paddingRight -
                    buttonSize * iconCount - gap * iconCount).coerceAtLeast(1)
                iconButton(R.drawable.ic_close, "Cancel", control, click = cancel)
                timer = TextView(service).apply {
                    text = elapsedLabel(elapsed)
                    contentDescription = "Elapsed recording time"
                    setTextColor(charcoal)
                    textSize = 16f
                    typeface = mono
                    gravity = Gravity.CENTER
                    setSingleLine()
                    setPadding(0, 0, 0, 0)
                    // Reserve room for every button and the longest timer label.
                    val labelWidth = ceil(paint.measureText("● 10:00")).toInt()
                    val timerWidth = maxOf(dp(120), labelWidth + dp(24)).coerceAtMost(timerSpace)
                    if (labelWidth > timerWidth) {
                        setTextSize(TypedValue.COMPLEX_UNIT_PX, textSize * timerWidth / labelWidth)
                    }
                    background = GradientDrawable().apply { setColor(white); cornerRadius = dp(24).toFloat() }
                    controls.addView(this, LinearLayout.LayoutParams(timerWidth, buttonSize).apply {
                        marginStart = gap; marginEnd = gap
                    })
                }
                if (hasProfiles) {
                    iconButton(if (profilesExpanded) R.drawable.ic_close else R.drawable.ic_menu,
                        if (profilesExpanded) "Hide cleanup profiles" else "Show cleanup profiles", control, endMargin = gap) {
                        profilesExpanded = !profilesExpanded
                        moreOpen = false
                        layout.post { show(state, keyboardTop, left, fraction, elapsed, profiles) }
                    }
                }
                iconButton(R.drawable.ic_check, "Stop without cleanup", red, click = stop)
                // The expanded menu aligns with the recording bar.
                controls.measure(View.MeasureSpec.makeMeasureSpec(availableWidth, View.MeasureSpec.AT_MOST),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
                val pillWidth = controls.measuredWidth
                val pillHeight = controls.measuredHeight
                controls.layoutParams = LinearLayout.LayoutParams(pillWidth, pillHeight)
                if (hasProfiles && profilesExpanded) {
                    val shortcuts = profiles.filter { it.shortcut }
                    val others = profiles.filterNot { it.shortcut }
                    val menu = LinearLayout(service).apply {
                        orientation = LinearLayout.VERTICAL
                        setPadding(gap, gap, gap, gap)
                        background = GradientDrawable().apply { setColor(charcoal); cornerRadius = dp(20).toFloat() }
                        elevation = dp(8).toFloat()
                    }
                    layout.addView(menu, LinearLayout.LayoutParams(pillWidth, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                        topMargin = gap
                    })
                    val scroll = ScrollView(service).apply { isVerticalScrollBarEnabled = false }
                    val choices = LinearLayout(service).apply { orientation = LinearLayout.VERTICAL }
                    scroll.addView(choices)
                    fun choice(text: String, description: String = text, icon: CleanupProfileIcon? = null, click: () -> Unit) {
                        choices.addView(Button(service).apply {
                            this.text = text
                            contentDescription = description
                            minWidth = 0
                            minimumWidth = 0
                            minHeight = 0
                            minimumHeight = 0
                            isAllCaps = false
                            setSingleLine()
                            ellipsize = android.text.TextUtils.TruncateAt.END
                            setPadding(dp(16), 0, dp(16), 0)
                            icon?.let {
                                val drawable = checkNotNull(service.getDrawable(it.drawableResource)).mutate().apply {
                                    setTint(white)
                                    setBounds(0, 0, dp(20), dp(20))
                                }
                                setCompoundDrawablesRelative(drawable, null, null, null)
                                compoundDrawablePadding = dp(12)
                            }
                            background = RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), GradientDrawable().apply {
                                setColor(Color.TRANSPARENT); cornerRadius = dp(12).toFloat()
                            }, GradientDrawable().apply { setColor(white); cornerRadius = dp(12).toFloat() })
                            setTextColor(white)
                            gravity = Gravity.CENTER_VERTICAL or Gravity.START
                            textSize = 14f
                            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                            setOnClickListener { click() }
                        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(48)))
                    }
                    (if (moreOpen) others else shortcuts).forEach { profile ->
                        choice(profile.name, "Stop and apply ${profile.name}", profile.icon) {
                            if (profile.model.isBlank()) Toast.makeText(service, "Choose a cleanup model for ${profile.name} in Settings.", Toast.LENGTH_LONG).show()
                            else finishWithProfile(profile)
                        }
                    }
                    if (others.isNotEmpty()) choice(if (moreOpen) "Back to shortcuts" else "More…") {
                        moreOpen = !moreOpen
                        layout.post { show(state, keyboardTop, left, fraction, elapsed, profiles) }
                    }
                    val available = (placement.bottom - placement.top - pillHeight -
                        gap - menu.paddingTop - menu.paddingBottom).coerceAtLeast(0)
                    menu.addView(scroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                        minOf(dp(240), available, dp(48) * choices.childCount)))
                    layout.scrollArea = scroll
                }
            }
            DictationState.Saving -> label("Saving…")
            is DictationState.Processing -> { controls.addView(ProgressBar(service).apply { indeterminateTintList = ColorStateList.valueOf(white) }, LinearLayout.LayoutParams(dp(28), dp(28))); label("Transcribing…") }
            is DictationState.Result -> { label("Saved"); button("Copy") { copy(state.text) }; button("Done", click = dismiss) }
            is DictationState.Error -> { label("Failed"); state.recordingId?.let { id -> button("Retry") { retry(id) } }; button("Details") { service.startActivity(android.content.Intent(service, com.notedown.MainActivity::class.java).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }; button("×", "Dismiss", dismiss) }
        }
        place(layout)
    }

    private fun elapsedLabel(elapsed: Long): CharSequence {
        val label = "● ${elapsed / 60}:${(elapsed % 60).toString().padStart(2, '0')}"
        return android.text.SpannableString(label).apply {
            setSpan(android.text.style.ForegroundColorSpan(red), 0, 1, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
    }

    private fun safePlacement(keyboardTop: Int?): OverlayPlacement {
        val margin = dp(12)
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            val metrics = wm.currentWindowMetrics
            val insets = metrics.windowInsets.getInsetsIgnoringVisibility(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            return OverlayPlacement(insets.left + margin, insets.top + margin,
                metrics.bounds.width() - insets.right - margin,
                minOf(metrics.bounds.height() - insets.bottom, keyboardTop ?: metrics.bounds.height()) - margin)
        }
        // API 29: visible frame excludes system bars; keyboardTop is in screen coordinates.
        val frame = android.graphics.Rect()
        view?.getWindowVisibleDisplayFrame(frame)
        val metrics = service.resources.displayMetrics
        if (frame.isEmpty) frame.set(0, dp(24), metrics.widthPixels, metrics.heightPixels - dp(48))
        return OverlayPlacement(frame.left + margin, frame.top + margin, frame.right - margin,
            minOf(frame.bottom, keyboardTop ?: frame.bottom) - margin)
    }

    private fun place(layout: LinearLayout) {
        val p = params ?: return
        layout.measure(View.MeasureSpec.makeMeasureSpec((placement.right - placement.left).coerceAtLeast(1), View.MeasureSpec.AT_MOST),
            View.MeasureSpec.makeMeasureSpec((placement.bottom - placement.top).coerceAtLeast(1), View.MeasureSpec.AT_MOST))
        p.x = placement.x(dockLeft, layout.measuredWidth)
        p.y = placement.y(verticalFraction, layout.measuredHeight)
        wm.updateViewLayout(layout, p)
    }
    private fun copy(text: String) {
        service.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Notedown transcript", text).apply {
            if (android.os.Build.VERSION.SDK_INT >= 33) description.extras = android.os.PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE", true) }
        })
        Toast.makeText(service, "Transcript copied", Toast.LENGTH_SHORT).show()
    }
    fun hide() { view?.let { wm.removeView(it) }; view = null; params = null; dragOrigin = null; lastRender = null; timer = null; moreOpen = false; profilesExpanded = false }
}
