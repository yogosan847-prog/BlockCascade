package com.blockcascade.app

import android.animation.ValueAnimator
import android.content.Context
import android.content.SharedPreferences
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import kotlin.math.min
import kotlin.random.Random

/**
 * Self-contained game engine + renderer for an 8x8 block-fitting puzzle.
 * Drag one of the three tray pieces onto the grid; full rows/columns clear.
 */
class GameView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    interface GameListener {
        fun onScoreChanged(score: Int, highScore: Int)
        fun onComboChanged(combo: Int)
        fun onGameOver(finalScore: Int)
    }

    var listener: GameListener? = null

    companion object {
        private const val EMPTY = -1
        private const val GRID_SIZE = 8
        private const val PREFS_NAME = "block_cascade_prefs"
        private const val KEY_HIGH_SCORE = "high_score"
    }

    // ---- Board state ----
    private val board = Array(GRID_SIZE) { IntArray(GRID_SIZE) { EMPTY } }

    private val palette = listOf(
        Color.parseColor("#FF6B6B"),
        Color.parseColor("#4ECDC4"),
        Color.parseColor("#FFD93D"),
        Color.parseColor("#6C5CE7"),
        Color.parseColor("#1B9CFC"),
        Color.parseColor("#FF9F43"),
        Color.parseColor("#26DE81")
    )

    // Each shape is a list of (row, col) offsets from its top-left cell.
    private val shapeBank: List<List<Pair<Int, Int>>> = listOf(
        listOf(0 to 0),                                                 // single
        listOf(0 to 0, 0 to 1),                                         // domino h
        listOf(0 to 0, 1 to 0),                                         // domino v
        listOf(0 to 0, 0 to 1, 0 to 2),                                 // tromino I h
        listOf(0 to 0, 1 to 0, 2 to 0),                                 // tromino I v
        listOf(0 to 0, 0 to 1, 1 to 0),                                 // tromino L
        listOf(0 to 0, 0 to 1, 1 to 1),                                 // tromino L
        listOf(0 to 1, 1 to 0, 1 to 1),                                 // tromino L
        listOf(0 to 0, 1 to 0, 1 to 1),                                 // tromino L
        listOf(0 to 0, 0 to 1, 0 to 2, 0 to 3),                         // tetromino I h
        listOf(0 to 0, 1 to 0, 2 to 0, 3 to 0),                         // tetromino I v
        listOf(0 to 0, 0 to 1, 1 to 0, 1 to 1),                         // square O
        listOf(0 to 0, 1 to 0, 2 to 0, 2 to 1),                         // tetromino L
        listOf(0 to 1, 1 to 1, 2 to 1, 2 to 0),                         // tetromino J
        listOf(0 to 1, 0 to 2, 1 to 0, 1 to 1),                         // tetromino S
        listOf(0 to 0, 0 to 1, 1 to 1, 1 to 2),                         // tetromino Z
        listOf(0 to 0, 0 to 1, 0 to 2, 1 to 1),                         // tetromino T
        listOf(0 to 0, 1 to 0, 2 to 0, 2 to 1, 2 to 2),                 // big L
        listOf(0 to 0, 0 to 1, 0 to 2, 1 to 0, 2 to 0),                 // big L mirrored
        listOf(0 to 1, 1 to 0, 1 to 1, 1 to 2, 2 to 1),                 // plus / cross
        listOf(0 to 0, 0 to 1, 0 to 2, 1 to 0, 1 to 1, 1 to 2),         // 2x3 rectangle
        listOf(0 to 0, 0 to 1, 1 to 0, 1 to 1, 2 to 0, 2 to 1),         // 3x2 rectangle
        listOf(0 to 0, 0 to 1, 0 to 2, 1 to 0, 1 to 1, 1 to 2, 2 to 0, 2 to 1, 2 to 2) // 3x3 square
    )

    class Piece(val cells: List<Pair<Int, Int>>, val color: Int) {
        val rows: Int get() = cells.maxOf { it.first } + 1
        val cols: Int get() = cells.maxOf { it.second } + 1
    }

    private var tray: MutableList<Piece?> = mutableListOf(null, null, null)

    private var score = 0
    private var highScore = 0
    private var combo = 0
    private var undosLeft = 3
    private lateinit var prefs: SharedPreferences

    // Drag state
    private var draggingIndex = -1
    private var dragX = 0f
    private var dragY = 0f
    private var hoverRow = -1
    private var hoverCol = -1
    private var hoverValid = false
    private var hintPiece: Piece? = null

    // Undo snapshot
    private class Snapshot(
        val board: Array<IntArray>,
        val tray: List<Piece?>,
        val score: Int,
        val combo: Int
    )
    private var lastSnapshot: Snapshot? = null

    // Layout metrics, computed in onSizeChanged
    private var cellSize = 0f
    private var boardLeft = 0f
    private var boardTop = 0f
    private var trayTop = 0f
    private var trayCellSize = 0f
    private val trayItemWidth: Float get() = width / 3f

    private val boardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#1E2140") }
    private val emptyCellPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#33FFFFFF")
        style = Paint.Style.FILL
    }
    private val cellPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ghostValidPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#5526DE81") }
    private val ghostInvalidPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#55FF6B6B") }
    private val comboTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 56f
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
    }

    private var comboPopupAlpha = 0f
    private var comboPopupText = ""

    init {
        prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        highScore = prefs.getInt(KEY_HIGH_SCORE, 0)
        refillTrayIfNeeded(force = true)
    }

    // ---- Public API for the hosting Activity ----

    fun pushInitialState() {
        listener?.onScoreChanged(score, highScore)
        listener?.onComboChanged(combo)
    }

    fun newGame() {
        for (r in 0 until GRID_SIZE) for (c in 0 until GRID_SIZE) board[r][c] = EMPTY
        score = 0
        combo = 0
        undosLeft = 3
        lastSnapshot = null
        hintPiece = null
        hoverRow = -1
        hoverCol = -1
        tray = mutableListOf(null, null, null)
        refillTrayIfNeeded(force = true)
        listener?.onScoreChanged(score, highScore)
        listener?.onComboChanged(combo)
        invalidate()
    }

    fun undo() {
        val snap = lastSnapshot ?: return
        if (undosLeft <= 0) return
        for (r in 0 until GRID_SIZE) board[r] = snap.board[r].copyOf()
        tray = snap.tray.toMutableList()
        score = snap.score
        combo = snap.combo
        undosLeft--
        lastSnapshot = null
        listener?.onScoreChanged(score, highScore)
        listener?.onComboChanged(combo)
        invalidate()
    }

    fun hint(): Boolean {
        for (piece in tray) {
            piece ?: continue
            for (r in 0 until GRID_SIZE) {
                for (c in 0 until GRID_SIZE) {
                    if (canPlace(piece, r, c)) {
                        hintPiece = piece
                        hoverRow = r
                        hoverCol = c
                        hoverValid = true
                        invalidate()
                        postDelayed({
                            if (draggingIndex < 0) {
                                hintPiece = null
                                hoverRow = -1
                                hoverCol = -1
                                invalidate()
                            }
                        }, 900)
                        return true
                    }
                }
            }
        }
        return false
    }

    // ---- Game logic ----

    private fun refillTrayIfNeeded(force: Boolean = false) {
        val needsRefill = force || tray.all { it == null }
        if (!needsRefill) return
        for (i in tray.indices) {
            val shape = shapeBank[Random.nextInt(shapeBank.size)]
            val color = palette[Random.nextInt(palette.size)]
            tray[i] = Piece(shape, color)
        }
    }

    private fun canPlace(piece: Piece, row: Int, col: Int): Boolean {
        for ((dr, dc) in piece.cells) {
            val r = row + dr
            val c = col + dc
            if (r !in 0 until GRID_SIZE || c !in 0 until GRID_SIZE) return false
            if (board[r][c] != EMPTY) return false
        }
        return true
    }

    private fun anyPlacementExists(): Boolean {
        for (piece in tray) {
            piece ?: continue
            for (r in 0 until GRID_SIZE) {
                for (c in 0 until GRID_SIZE) {
                    if (canPlace(piece, r, c)) return true
                }
            }
        }
        return false
    }

    private fun place(piece: Piece, row: Int, col: Int) {
        for ((dr, dc) in piece.cells) board[row + dr][col + dc] = piece.color
    }

    private fun clearFullLines(): Int {
        val fullRows = (0 until GRID_SIZE).filter { r -> (0 until GRID_SIZE).all { c -> board[r][c] != EMPTY } }
        val fullCols = (0 until GRID_SIZE).filter { c -> (0 until GRID_SIZE).all { r -> board[r][c] != EMPTY } }
        for (r in fullRows) for (c in 0 until GRID_SIZE) board[r][c] = EMPTY
        for (c in fullCols) for (r in 0 until GRID_SIZE) board[r][c] = EMPTY
        return fullRows.size + fullCols.size
    }

    // ---- Layout ----

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        val boardPixels = min(w.toFloat(), h * 0.62f)
        cellSize = boardPixels / GRID_SIZE
        boardLeft = (w - cellSize * GRID_SIZE) / 2f
        boardTop = h * 0.08f
        trayTop = boardTop + cellSize * GRID_SIZE + h * 0.06f
        trayCellSize = cellSize * 0.62f
    }

    // ---- Drawing ----

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val boardRect = RectF(boardLeft, boardTop, boardLeft + cellSize * GRID_SIZE, boardTop + cellSize * GRID_SIZE)
        canvas.drawRoundRect(boardRect, 24f, 24f, boardPaint)

        for (r in 0 until GRID_SIZE) {
            for (c in 0 until GRID_SIZE) {
                val left = boardLeft + c * cellSize
                val top = boardTop + r * cellSize
                val rect = RectF(left + 3f, top + 3f, left + cellSize - 3f, top + cellSize - 3f)
                if (board[r][c] != EMPTY) {
                    cellPaint.color = board[r][c]
                    canvas.drawRoundRect(rect, 10f, 10f, cellPaint)
                } else {
                    canvas.drawRoundRect(rect, 10f, 10f, emptyCellPaint)
                }
            }
        }

        val ghostPiece = if (draggingIndex >= 0) tray.getOrNull(draggingIndex) else hintPiece
        if (ghostPiece != null && hoverRow >= 0 && hoverCol >= 0) {
            val paint = if (hoverValid) ghostValidPaint else ghostInvalidPaint
            for ((dr, dc) in ghostPiece.cells) {
                val r = hoverRow + dr
                val c = hoverCol + dc
                if (r in 0 until GRID_SIZE && c in 0 until GRID_SIZE) {
                    val left = boardLeft + c * cellSize
                    val top = boardTop + r * cellSize
                    canvas.drawRoundRect(
                        RectF(left + 3f, top + 3f, left + cellSize - 3f, top + cellSize - 3f),
                        10f, 10f, paint
                    )
                }
            }
        }

        for (i in tray.indices) {
            val piece = tray[i] ?: continue
            if (i == draggingIndex) continue
            drawPieceInTray(canvas, piece, i)
        }

        if (draggingIndex >= 0) {
            val piece = tray.getOrNull(draggingIndex)
            if (piece != null) drawPieceFloating(canvas, piece, dragX, dragY)
        }

        if (comboPopupAlpha > 0f) {
            comboTextPaint.alpha = (comboPopupAlpha * 255).toInt()
            canvas.drawText(comboPopupText, width / 2f, boardTop - 24f, comboTextPaint)
        }
    }

    private fun drawPieceInTray(canvas: Canvas, piece: Piece, slot: Int) {
        val slotCenterX = trayItemWidth * slot + trayItemWidth / 2f
        val pw = piece.cols * trayCellSize
        val originX = slotCenterX - pw / 2f
        val originY = trayTop
        cellPaint.color = piece.color
        for ((dr, dc) in piece.cells) {
            val left = originX + dc * trayCellSize
            val top = originY + dr * trayCellSize
            canvas.drawRoundRect(
                RectF(left + 2f, top + 2f, left + trayCellSize - 2f, top + trayCellSize - 2f),
                8f, 8f, cellPaint
            )
        }
    }

    private fun drawPieceFloating(canvas: Canvas, piece: Piece, centerX: Float, centerY: Float) {
        val pw = piece.cols * cellSize
        val ph = piece.rows * cellSize
        val originX = centerX - pw / 2f
        val originY = centerY - ph / 2f
        cellPaint.color = piece.color
        for ((dr, dc) in piece.cells) {
            val left = originX + dc * cellSize
            val top = originY + dr * cellSize
            canvas.drawRoundRect(
                RectF(left + 3f, top + 3f, left + cellSize - 3f, top + cellSize - 3f),
                10f, 10f, cellPaint
            )
        }
    }

    // ---- Touch handling ----

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val slot = trayIndexAt(event.x, event.y)
                if (slot != null && tray[slot] != null) {
                    draggingIndex = slot
                    hintPiece = null
                    dragX = event.x
                    dragY = event.y - cellSize * 1.4f
                    updateHover()
                    invalidate()
                    return true
                }
            }
            MotionEvent.ACTION_MOVE -> {
                if (draggingIndex >= 0) {
                    dragX = event.x
                    dragY = event.y - cellSize * 1.4f
                    updateHover()
                    invalidate()
                    return true
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (draggingIndex >= 0) {
                    attemptDrop()
                    draggingIndex = -1
                    hoverRow = -1
                    hoverCol = -1
                    invalidate()
                    return true
                }
            }
        }
        return super.onTouchEvent(event)
    }

    private fun trayIndexAt(x: Float, y: Float): Int? {
        if (y < trayTop - cellSize * 0.3f) return null
        val slot = (x / trayItemWidth).toInt()
        return slot.coerceIn(0, 2)
    }

    private fun updateHover() {
        val piece = tray.getOrNull(draggingIndex) ?: return
        val pw = piece.cols * cellSize
        val ph = piece.rows * cellSize
        val originX = dragX - pw / 2f
        val originY = dragY - ph / 2f
        val col = floorDiv(originX - boardLeft, cellSize)
        val row = floorDiv(originY - boardTop, cellSize)
        hoverRow = row
        hoverCol = col
        hoverValid = canPlace(piece, row, col)
    }

    private fun floorDiv(value: Float, divisor: Float): Int {
        val q = value / divisor
        return if (q < 0) q.toInt() - 1 else q.toInt()
    }

    private fun attemptDrop() {
        val piece = tray.getOrNull(draggingIndex) ?: return
        if (hoverRow < 0 || hoverCol < 0 || !canPlace(piece, hoverRow, hoverCol)) return

        lastSnapshot = Snapshot(
            Array(GRID_SIZE) { board[it].copyOf() },
            tray.toList(),
            score,
            combo
        )

        place(piece, hoverRow, hoverCol)
        tray[draggingIndex] = null
        score += piece.cells.size
        vibrate(15)

        val cleared = clearFullLines()
        if (cleared > 0) {
            combo++
            val bonus = cleared * 10 * combo
            score += bonus
            comboPopupText = if (combo > 1) "COMBO x$combo  +$bonus" else "+$bonus"
            comboPopupAlpha = 1f
            animateComboFade()
            vibrate(35)
        } else {
            combo = 0
        }

        if (score > highScore) {
            highScore = score
            prefs.edit().putInt(KEY_HIGH_SCORE, highScore).apply()
        }
        listener?.onScoreChanged(score, highScore)
        listener?.onComboChanged(combo)

        refillTrayIfNeeded()

        if (!anyPlacementExists()) {
            listener?.onGameOver(score)
        }
    }

    private fun animateComboFade() {
        ValueAnimator.ofFloat(1f, 0f).apply {
            duration = 700
            addUpdateListener {
                comboPopupAlpha = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    // ---- Haptics ----

    private fun vibrate(ms: Long) {
        val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            vm?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
        if (vibrator == null || !vibrator.hasVibrator()) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            vibrator.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE))
        } else {
            @Suppress("DEPRECATION")
            vibrator.vibrate(ms)
        }
    }
}
