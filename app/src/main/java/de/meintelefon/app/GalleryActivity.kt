package de.meintelefon.app

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.provider.MediaStore.Files.FileColumns as F
import android.util.LruCache
import android.util.Size
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.AbsListView
import android.widget.BaseAdapter
import android.widget.FrameLayout
import android.widget.GridView
import android.widget.ImageView
import android.widget.TextView
import android.widget.VideoView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.abs

/** Fotos und Videos auf dem Handy (neueste zuerst). */
object Photos {
    val PERMS: Array<String> = if (android.os.Build.VERSION.SDK_INT >= 33)
        arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO)
    else arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)

    fun allowed(c: Context) = PERMS.all { Phone.has(c, it) }

    class Item(val id: Long, val date: Long, val video: Boolean, val duration: Long) {
        val uri: Uri
            get() = ContentUris.withAppendedId(
                if (video) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id
            )
    }

    fun list(c: Context): List<Item> {
        if (PERMS.none { Phone.has(c, it) }) return emptyList()
        val out = ArrayList<Item>()
        try {
            c.contentResolver.query(
                MediaStore.Files.getContentUri("external"),
                arrayOf(F._ID, F.MEDIA_TYPE, MediaStore.MediaColumns.DATE_TAKEN, F.DATE_ADDED, MediaStore.MediaColumns.DURATION),
                "${F.MEDIA_TYPE} IN (${F.MEDIA_TYPE_IMAGE}, ${F.MEDIA_TYPE_VIDEO})",
                null, "${F.DATE_ADDED} DESC"
            )?.use {
                while (it.moveToNext()) {
                    val taken = it.getLong(2)
                    out += Item(
                        it.getLong(0), if (taken > 0) taken else it.getLong(3) * 1000,
                        it.getInt(1) == F.MEDIA_TYPE_VIDEO, it.getLong(4)
                    )
                }
            }
        } catch (_: Exception) {
        }
        return out
    }

    fun duration(ms: Long): String {
        val s = ms / 1000
        return if (s >= 3600) String.format("%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60)
        else String.format("%d:%02d", s / 60, s % 60)
    }

    val pool = Executors.newFixedThreadPool(2)
    val thumbs = object : LruCache<Long, Bitmap>((Runtime.getRuntime().maxMemory() / 8 / 1024).toInt()) {
        override fun sizeOf(key: Long, value: Bitmap) = value.byteCount / 1024
    }
}

/** Übersicht: große Vorschaubilder in zwei Spalten. Videos haben ein ▶ und ihre Länge. */
class GalleryActivity : BaseActivity() {
    private var items: List<Photos.Item> = emptyList()
    private val h = Handler(Looper.getMainLooper())
    private var asked = false
    private var built = false

    override fun onResume() {
        super.onResume()
        if (!Photos.allowed(this)) {
            screen("Fotos")
            add(Ui.text(this, "Die App darf die Fotos und Videos noch nicht sehen.", 26f))
            add(Ui.button(this, "Fotos und Videos erlauben", C.WARN, 26f) { requestPermissions(Photos.PERMS, 3) })
            if (!asked) { asked = true; requestPermissions(Photos.PERMS, 3) }
            built = false
            return
        }
        val now = Photos.list(this)
        if (built && now.map { it.id } == items.map { it.id }) return
        items = now
        build()
    }

    @Deprecated("Activity API")
    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (Photos.allowed(this)) { items = Photos.list(this); build() }
    }

    private fun build() {
        built = true
        screen("Fotos", scroll = false)
        if (items.isEmpty()) {
            add(Ui.text(this, "Noch keine Fotos auf dem Handy.", 26f).apply { gravity = Gravity.CENTER })
            return
        }
        val cell = (resources.displayMetrics.widthPixels - dp(40)) / 2
        val grid = GridView(this).apply {
            numColumns = 2
            horizontalSpacing = dp(8)
            verticalSpacing = dp(8)
            stretchMode = GridView.STRETCH_COLUMN_WIDTH
            setBackgroundColor(C.BG)
            adapter = object : BaseAdapter() {
                override fun getCount() = items.size
                override fun getItem(p: Int) = items[p]
                override fun getItemId(p: Int) = items[p].id
                override fun getView(p: Int, convert: View?, parent: ViewGroup): View {
                    val frame = (convert as? FrameLayout) ?: cellView(cell)
                    val iv = frame.getChildAt(0) as ImageView
                    val badge = frame.getChildAt(1) as TextView
                    val item = items[p]
                    iv.tag = item.id
                    badge.visibility = if (item.video) View.VISIBLE else View.GONE
                    badge.text = "▶ " + Photos.duration(item.duration)
                    val cached = Photos.thumbs.get(item.id)
                    if (cached != null) iv.setImageBitmap(cached)
                    else {
                        iv.setImageDrawable(null)
                        Photos.pool.execute {
                            val bmp = try {
                                contentResolver.loadThumbnail(item.uri, Size(cell, cell), null)
                            } catch (_: Exception) { null } ?: return@execute
                            Photos.thumbs.put(item.id, bmp)
                            h.post { if (iv.tag == item.id) iv.setImageBitmap(bmp) }
                        }
                    }
                    return frame
                }
            }
            setOnItemClickListener { _, _, pos, _ ->
                startActivity(Intent(this@GalleryActivity, PhotoActivity::class.java).putExtra("pos", pos))
            }
        }
        body.addView(grid, Ui.lp(MATCH, 0, 1f))
    }

    private fun cellView(cell: Int) = FrameLayout(this).apply {
        layoutParams = AbsListView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, cell)
        background = Ui.shape(C.TILE, 0f, C.CARD, dp(2))
        val pad = dp(2); setPadding(pad, pad, pad, pad)
        addView(ImageView(context).apply { scaleType = ImageView.ScaleType.CENTER_CROP },
            FrameLayout.LayoutParams(MATCH, MATCH))
        addView(TextView(context).apply {
            setTextColor(Color.WHITE)
            textSize = 22f
            typeface = Typeface.DEFAULT_BOLD
            setBackgroundColor(0xCC000000.toInt())
            val p = dp(6); setPadding(p * 2, p, p * 2, p)
        }, FrameLayout.LayoutParams(WRAP, WRAP, Gravity.BOTTOM or Gravity.START))
    }
}

/**
 * Ein Foto oder Video bildschirmfüllend. Große Pfeile unten (oder wischen) für das nächste/vorige.
 * Fotos: doppelt tippen vergrößert. Videos: großer Knopf zum Abspielen / Anhalten.
 */
class PhotoActivity : BaseActivity() {
    private var items: List<Photos.Item> = emptyList()
    private var pos = 0
    private var image: ZoomImageView? = null
    private var video: VideoView? = null
    private var playBtn: TextView? = null
    private val h = Handler(Looper.getMainLooper())
    private var loadToken = 0
    private var zoomed = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        items = Photos.list(this)
        pos = intent.getIntExtra("pos", 0).coerceIn(0, (items.size - 1).coerceAtLeast(0))
        build()
    }

    override fun onPause() {
        video?.pause(); updatePlay()
        super.onPause()
    }

    private fun build() {
        video?.stopPlayback()
        video = null; image = null; playBtn = null
        screen(title(), scroll = false)
        if (items.isEmpty()) { finish(); return }
        val item = items[pos]

        val gestures = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent) = true
            override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                if (item.video) { togglePlay(); return true }
                return false
            }
            override fun onFling(e1: MotionEvent?, e2: MotionEvent, vx: Float, vy: Float): Boolean {
                if (zoomed || e1 == null) return false
                val dx = e2.x - e1.x
                if (abs(dx) > dp(80) && abs(dx) > abs(e2.y - e1.y)) { go(if (dx < 0) 1 else -1); return true }
                return false
            }
        })

        val stage = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        if (item.video) {
            val vv = VideoView(this).apply {
                setVideoURI(item.uri)
                setOnPreparedListener { it.seekTo(1) }   // erstes Bild zeigen
                setOnCompletionListener { updatePlay() }
                setOnErrorListener { _, _, _ -> Phone.toast(this@PhotoActivity, "Video kann nicht abgespielt werden."); true }
            }
            video = vv
            stage.addView(vv, FrameLayout.LayoutParams(MATCH, MATCH, Gravity.CENTER))
        } else {
            val iv = ZoomImageView(this).apply { onSwipe = { go(it) } }
            image = iv
            stage.addView(iv, FrameLayout.LayoutParams(MATCH, MATCH))
        }
        // Video: durchsichtige Fläche darüber fängt Tippen und Wischen ab
        if (item.video) stage.addView(View(this).apply { setOnTouchListener { _, e -> gestures.onTouchEvent(e) } },
            FrameLayout.LayoutParams(MATCH, MATCH))
        body.addView(stage, Ui.lp(MATCH, 0, 1f))

        if (!item.video) add(Ui.text(this, "Mit zwei Fingern vergrößern · Wischen = nächstes", 18f, C.MUTED).apply { gravity = Gravity.CENTER })

        val nav = Ui.row(this)
        nav.addView(Ui.tile(this, R.drawable.ic_arrow_left, "Zurück", C.TEAL, labelSp = 22f) { go(-1) }.view, Ui.lp(0, MATCH, 1f, dp(4)))
        if (item.video) {
            val b = Ui.button(this, "", C.GREEN, 30f) { togglePlay() }.apply { minHeight = 0 }
            playBtn = b
            nav.addView(b, Ui.lp(0, MATCH, 1.3f, dp(4)))
        }
        nav.addView(Ui.tile(this, R.drawable.ic_arrow_right, "Weiter", C.TEAL, labelSp = 22f) { go(1) }.view, Ui.lp(0, MATCH, 1f, dp(4)))
        body.addView(nav, Ui.lp(MATCH, dp(120)))

        if (item.video) updatePlay() else show(item)
    }

    private fun togglePlay() {
        val v = video ?: return
        if (v.isPlaying) v.pause() else v.start()
        updatePlay()
    }

    private fun updatePlay() {
        val b = playBtn ?: return
        val playing = video?.isPlaying == true
        b.text = if (playing) "❚❚ Anhalten" else "▶ Abspielen"
        b.background = Ui.pressable(this, if (playing) C.ORANGE else C.GREEN, filled = true)
        b.setTextColor(Color.BLACK)
    }

    private fun title(): String {
        if (items.isEmpty()) return "Foto"
        val it = items[pos]
        val d = SimpleDateFormat("d. MMMM yyyy", Locale.GERMANY).format(Date(it.date))
        val what = if (it.video) "Video" else "Foto"
        return "$what ${pos + 1} von ${items.size}\n$d"
    }

    private fun go(step: Int) {
        val n = pos + step
        if (n < 0 || n >= items.size) {
            Phone.toast(this, if (n < 0) "Das ist das neueste." else "Das ist das letzte.")
            return
        }
        pos = n
        zoomed = false
        build()
    }

    /** Foto in Bildschirmgröße laden (spart Speicher, dreht automatisch richtig herum). */
    private fun show(item: Photos.Item) {
        val iv = image ?: return
        val token = ++loadToken
        Photos.thumbs.get(item.id)?.let { iv.setImageBitmap(it) }
        val max = maxOf(resources.displayMetrics.widthPixels, resources.displayMetrics.heightPixels)
        Photos.pool.execute {
            val bmp = try {
                ImageDecoder.decodeBitmap(ImageDecoder.createSource(contentResolver, item.uri)) { dec, info, _ ->
                    val s = info.size
                    val scale = max.toFloat() / maxOf(s.width, s.height)
                    if (scale < 1f) dec.setTargetSize((s.width * scale).toInt().coerceAtLeast(1), (s.height * scale).toInt().coerceAtLeast(1))
                    dec.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                }
            } catch (_: Exception) { null }
            h.post {
                if (token != loadToken || isDestroyed) return@post
                if (bmp != null) image?.setImageBitmap(bmp) else Phone.toast(this, "Foto kann nicht angezeigt werden.")
            }
        }
    }
}

/**
 * Foto-Ansicht wie in einer normalen Galerie:
 * mit zwei Fingern vergrößern, mit einem Finger verschieben, doppelt tippen = vergrößern/zurück,
 * wischen (wenn nicht vergrößert) = nächstes/voriges Foto.
 */
class ZoomImageView(c: Context) : ImageView(c) {
    var onSwipe: ((Int) -> Unit)? = null
    private val m = android.graphics.Matrix()
    private var base = 1f          // Faktor für „ganzes Bild sichtbar“
    private val maxZoom = 5f
    private val rect = android.graphics.RectF()

    private val scale get() = FloatArray(9).also { m.getValues(it) }[android.graphics.Matrix.MSCALE_X] / base

    init {
        scaleType = ScaleType.MATRIX
    }

    override fun setImageBitmap(bm: Bitmap?) {
        val keep = drawable != null && bm != null && drawable.intrinsicWidth > 0 &&
            abs(drawable.intrinsicWidth.toFloat() / drawable.intrinsicHeight - bm.width.toFloat() / bm.height) < 0.01f && scale > 1.01f
        val old = if (keep) android.graphics.Matrix(m) else null
        val oldW = drawable?.intrinsicWidth ?: 0
        super.setImageBitmap(bm)
        if (old != null && bm != null && oldW > 0) {
            // Schärferes Bild nachgeladen, während vergrößert: Ausschnitt beibehalten
            val f = oldW.toFloat() / bm.width
            m.set(old); m.preScale(f, f); base *= f
            imageMatrix = m
        } else fit()
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        super.onSizeChanged(w, h, ow, oh)
        fit()
    }

    /** Ganzes Bild zentriert einpassen. */
    private fun fit() {
        val d = drawable ?: return
        if (width == 0 || d.intrinsicWidth <= 0) return
        base = minOf(width.toFloat() / d.intrinsicWidth, height.toFloat() / d.intrinsicHeight)
        m.reset()
        m.postScale(base, base)
        m.postTranslate((width - d.intrinsicWidth * base) / 2, (height - d.intrinsicHeight * base) / 2)
        imageMatrix = m
    }

    /** Bild nie aus dem Bildschirm schieben; kleiner als der Bildschirm = mittig. */
    private fun clamp() {
        val d = drawable ?: return
        rect.set(0f, 0f, d.intrinsicWidth.toFloat(), d.intrinsicHeight.toFloat())
        m.mapRect(rect)
        val dx = when {
            rect.width() <= width -> (width - rect.width()) / 2 - rect.left
            rect.left > 0 -> -rect.left
            rect.right < width -> width - rect.right
            else -> 0f
        }
        val dy = when {
            rect.height() <= height -> (height - rect.height()) / 2 - rect.top
            rect.top > 0 -> -rect.top
            rect.bottom < height -> height - rect.bottom
            else -> 0f
        }
        m.postTranslate(dx, dy)
        imageMatrix = m
    }

    private fun zoomBy(f: Float, px: Float, py: Float) {
        val target = (scale * f).coerceIn(1f, maxZoom)
        val real = target / scale
        m.postScale(real, real, px, py)
        clamp()
    }

    private val scaler = android.view.ScaleGestureDetector(c, object : android.view.ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(d: android.view.ScaleGestureDetector): Boolean {
            zoomBy(d.scaleFactor, d.focusX, d.focusY); return true
        }
    })

    private val gestures = GestureDetector(c, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent) = true
        override fun onScroll(e1: MotionEvent?, e2: MotionEvent, dx: Float, dy: Float): Boolean {
            if (scale <= 1.01f || scaler.isInProgress) return false
            m.postTranslate(-dx, -dy); clamp(); return true
        }
        override fun onDoubleTap(e: MotionEvent): Boolean {
            if (scale > 1.01f) fit() else zoomBy(2.5f, e.x, e.y)
            return true
        }
        override fun onFling(e1: MotionEvent?, e2: MotionEvent, vx: Float, vy: Float): Boolean {
            if (scale > 1.01f || e1 == null || e2.pointerCount > 1) return false
            val dx = e2.x - e1.x
            if (abs(dx) > width / 6f && abs(dx) > abs(e2.y - e1.y)) { onSwipe?.invoke(if (dx < 0) 1 else -1); return true }
            return false
        }
    })

    private var multi = false

    @android.annotation.SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_DOWN) multi = false
        if (e.pointerCount > 1) multi = true
        scaler.onTouchEvent(e)
        // Nach dem Zoomen mit zwei Fingern kein versehentliches Wischen zum nächsten Foto
        if (!multi || e.actionMasked != MotionEvent.ACTION_UP) gestures.onTouchEvent(e)
        return true
    }
}