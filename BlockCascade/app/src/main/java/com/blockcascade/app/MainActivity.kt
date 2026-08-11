package com.blockcascade.app

import android.os.Bundle
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity(), GameView.GameListener {

    private lateinit var gameView: GameView
    private lateinit var scoreText: TextView
    private lateinit var highScoreText: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        gameView = findViewById(R.id.gameView)
        scoreText = findViewById(R.id.scoreText)
        highScoreText = findViewById(R.id.highScoreText)

        gameView.listener = this
        gameView.pushInitialState()

        findViewById<Button>(R.id.newGameButton).setOnClickListener {
            gameView.newGame()
        }
        findViewById<Button>(R.id.undoButton).setOnClickListener {
            gameView.undo()
        }
        findViewById<Button>(R.id.hintButton).setOnClickListener {
            val found = gameView.hint()
            if (!found) Toast.makeText(this, "No hint available", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onScoreChanged(score: Int, highScore: Int) {
        scoreText.text = score.toString()
        highScoreText.text = "Best: $highScore"
    }

    override fun onComboChanged(combo: Int) {
        // Reserved for future combo UI (the in-board popup already shows combo feedback).
    }

    override fun onGameOver(finalScore: Int) {
        AlertDialog.Builder(this)
            .setTitle(R.string.game_over_title)
            .setMessage("Score: $finalScore")
            .setCancelable(false)
            .setPositiveButton(R.string.play_again) { dialog, _ ->
                gameView.newGame()
                dialog.dismiss()
            }
            .show()
    }
}
