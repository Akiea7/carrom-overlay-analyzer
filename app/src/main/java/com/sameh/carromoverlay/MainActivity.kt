package com.sameh.carromoverlay

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.text.method.PasswordTransformationMethod
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {

    companion object {
        private const val PREFS_NAME = "mustafiz_prefs"
        private const val KEY_PASSWORD = "app_password"
        private const val KEY_GAME_ID = "game_id"
        private const val DEFAULT_PASSWORD = "1234" // كلمة المرور الافتراضية
    }

    private val projectionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { res ->
        if (res.resultCode == Activity.RESULT_OK && res.data != null) {
            val intent = Intent(this, OverlayService::class.java).apply {
                putExtra("RESULT_CODE", res.resultCode)
                putExtra("DATA", res.data)
            }
            startForegroundService(intent)
            Toast.makeText(this, "✅ تم تشغيل المستفز بنجاح", Toast.LENGTH_SHORT).show()
            finish()
        } else {
            Toast.makeText(this, "❌ تم إلغاء الإذن", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildSplashScreen()
    }

    private fun buildSplashScreen() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(0xFF0A0614.toInt(), 0xFF1A0A2E.toInt(), 0xFF0A0614.toInt())
            )
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            setPadding(40, 60, 40, 40)
        }

        // ===== الشعار (دائرة بنفسجية نيون) =====
        val logoContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, 30)
        }
        val logo = ImageView(this).apply {
            setImageResource(android.R.drawable.ic_menu_compass)
            setColorFilter(0xFFD8B4FE.toInt())
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(0xFF1A0A2E.toInt())
                setStroke(6, 0xFFA855F7.toInt())
            }
            val size = dp(110f)
            layoutParams = LinearLayout.LayoutParams(size, size)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            setPadding(20, 20, 20, 20)
        }
        logoContainer.addView(logo)

        // ===== العنوان =====
        val title = TextView(this).apply {
            text = "👑 المستفز"
            textSize = 36f
            setTextColor(0xFFFFFFFF.toInt())
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(0, 20, 0, 10)
        }

        // ===== الوصف =====
        val subtitle = TextView(this).apply {
            text = "هاك لعبة كاروم في لودو\nمحلل لوحة الكاروم وتوقع مسارات الضربات"
            textSize = 14f
            setTextColor(0xFF9CA3AF.toInt())
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, 40)
        }

        // ===== صورة لوحة كاروم رمزية =====
        val boardIcon = ImageView(this).apply {
            setImageResource(android.R.drawable.ic_menu_gallery)
            setColorFilter(0xFFA855F7.toInt())
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 20f
                setColor(0xFF160A2B.toInt())
                setStroke(3, 0xFFA855F7.toInt())
            }
            val size = dp(140f)
            layoutParams = LinearLayout.LayoutParams(size, size)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            setPadding(20, 20, 20, 20)
            setPadding(0, 0, 0, 30)
        }

        // ===== حقل كلمة المرور =====
        val passwordLayout = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(14f).toFloat()
                setColor(0xFF160A2B.toInt())
                setStroke(2, 0xFFA855F7.toInt())
            }
            setPadding(16, 4, 16, 4)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(56f)
            ).apply {
                setMargins(0, 0, 0, 20)
            }
        }

        val lockIcon = TextView(this).apply {
            text = "🔒"
            textSize = 20f
            setPadding(0, 0, 12, 0)
        }

        val passwordInput = EditText(this).apply {
            hint = "أدخل كلمة المرور"
            setTextColor(0xFFFFFFFF.toInt())
            setHintTextColor(0xFF6B7280.toInt())
            textSize = 16f
            background = null
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
            transformationMethod = PasswordTransformationMethod.getInstance()
            setPadding(0, 0, 0, 0)
        }

        val toggleVisibility = TextView(this).apply {
            text = "👁"
            textSize = 20f
            setPadding(12, 0, 0, 0)
            setOnClickListener {
                if (passwordInput.inputType == (InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD)) {
                    passwordInput.inputType = InputType.TYPE_CLASS_NUMBER
                    passwordInput.transformationMethod = null
                    text = "🙈"
                } else {
                    passwordInput.inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
                    passwordInput.transformationMethod = PasswordTransformationMethod.getInstance()
                    text = "👁"
                }
                passwordInput.setSelection(passwordInput.text.length)
            }
        }

        passwordLayout.addView(lockIcon)
        passwordLayout.addView(passwordInput)
        passwordLayout.addView(toggleVisibility)

        // ===== زر فتح التطبيق =====
        val openBtn = Button(this).apply {
            text = "🚀 فتح التطبيق"
            textSize = 18f
            setTextColor(0xFFFFFFFF.toInt())
            typeface = Typeface.DEFAULT_BOLD
            isAllCaps = false
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(14f).toFloat()
                setColor(0xFF7C3AED.toInt())
                setStroke(2, 0xFFA855F7.toInt())
            }
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(60f)
            ).apply {
                setMargins(0, 0, 0, 20)
            }
            setOnClickListener {
                val pwd = passwordInput.text.toString()
                val savedPwd = getPrefs().getString(KEY_PASSWORD, DEFAULT_PASSWORD) ?: DEFAULT_PASSWORD
                if (pwd == savedPwd) {
                    ensureOverlayThenCapture()
                } else {
                    Toast.makeText(this@MainActivity, "❌ كلمة المرور خاطئة", Toast.LENGTH_SHORT).show()
                    passwordInput.text.clear()
                }
            }
        }

        // ===== عرض ID الحساب =====
        val gameId = getPrefs().getString(KEY_GAME_ID, "54574145998") ?: "54574145998"
        val idContainer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(12f).toFloat()
                setColor(0xFF160A2B.toInt())
                setStroke(2, 0xFF4C1D95.toInt())
            }
            setPadding(20, 16, 20, 16)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                setMargins(0, 20, 0, 0)
            }
        }

        val idLabel = TextView(this).apply {
            text = "LD"
            textSize = 18f
            setTextColor(0xFFD8B4FE.toInt())
            typeface = Typeface.DEFAULT_BOLD
            setPadding(0, 0, 20, 0)
        }

        val idInfo = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val idTitle = TextView(this).apply {
            text = "حسابي في اللعبة"
            textSize = 11f
            setTextColor(0xFF9CA3AF.toInt())
        }
        val idValue = TextView(this).apply {
            text = gameId
            textSize = 16f
            setTextColor(0xFFFFFFFF.toInt())
            typeface = Typeface.DEFAULT_BOLD
        }
        idInfo.addView(idTitle)
        idInfo.addView(idValue)

        val gameIcon = TextView(this).apply {
            text = "🎮"
            textSize = 24f
        }

        idContainer.addView(idLabel)
        idContainer.addView(idInfo)
        idContainer.addView(gameIcon)

        // ===== تجميع كل العناصر =====
        root.addView(logoContainer)
        root.addView(title)
        root.addView(subtitle)
        root.addView(boardIcon)
        root.addView(passwordLayout)
        root.addView(openBtn)
        root.addView(idContainer)

        setContentView(root)
    }

    private fun ensureOverlayThenCapture() {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "⚠️ يجب منح صلاحية الظهور فوق التطبيقات", Toast.LENGTH_LONG).show()
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            return
        }
        val mgr = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        projectionLauncher.launch(mgr.createScreenCaptureIntent())
    }

    private fun getPrefs() = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun dp(v: Float) = (v * resources.displayMetrics.density).toInt()
}
