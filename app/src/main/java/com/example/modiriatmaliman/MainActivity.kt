package com.example.modiriatmaliman

import androidx.fragment.app.FragmentActivity
import android.app.AlertDialog
import android.os.Bundle
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.widget.*
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.text.Editable
import android.text.TextWatcher
import java.text.NumberFormat
import java.util.Locale
import java.io.File
import java.io.FileOutputStream

/** Central, persisted Light/Dark palette shared by every Android screen. */
internal object FinancePalette {
    private var dark = false
    val isDark: Boolean get() = dark

    fun configure(context: android.content.Context) {
        dark = context.getSharedPreferences("finance_appearance", android.content.Context.MODE_PRIVATE)
            .getBoolean("dark_mode", false)
    }

    fun toggle(context: android.content.Context) {
        dark = !dark
        context.getSharedPreferences("finance_appearance", android.content.Context.MODE_PRIVATE)
            .edit().putBoolean("dark_mode", dark).apply()
    }

    private fun color(light: String, night: String) =
        android.graphics.Color.parseColor(if (dark) night else light)

    val primary get() = color("#172B4D", "#F2F7FF")
    val accent get() = color("#315F9D", "#8FC8FF")
    val gold get() = color("#B68A45", "#E5C477")
    val background get() = color("#EDF3FA", "#071426")
    val surface get() = color("#F8FBFF", "#14263D")
    val border get() = color("#D3E0F0", "#35516F")
    val secondary get() = color("#526783", "#C1D3E8")
    val mutedIcon get() = color("#6D819C", "#91A9C5")
    val danger get() = color("#DC2626", "#F87171")
    val white get() = surface
    val onAccent get() = color("#FFFFFF", "#052E24")
    val accentSoft get() = color("#E6F0FC", "#1C3B5C")
    val accentTint get() = if (dark) 0x338FC8FF else 0x22315F9D
    val rippleWhite get() = if (dark) 0x338FC8FF else 0x22315F9D
    val goldSoft get() = color("#FFF8E8", "#342D20")
    val dangerSoft get() = color("#FFF0F1", "#432431")
    val blueSoft get() = color("#E7F0FC", "#1A3555")
    val surfaceAlt get() = color("#E8EFF8", "#1B304A")
    val goldDeep get() = color("#8A6428", "#F3D58C")
    val goldBorder get() = color("#DCC99F", "#6B5A3B")
    val accentBorder get() = color("#B7D5F5", "#4778A8")
    val dangerBorder get() = color("#FECACA", "#7F1D1D")
}

private fun latinDigits(value: String): String = value
    .replace(Regex("[۰-۹]")) { (it.value[0].code - '۰'.code).toString() }
    .replace(Regex("[٠-٩]")) { (it.value[0].code - '٠'.code).toString() }

private fun persianDigits(value: String): String = value.map {
    if (it in '0'..'9') ('۰'.code + (it.code - '0'.code)).toChar() else it
}.joinToString("")

/** Gregorian date to Jalali date. Returned month/day are one-based. */
private fun gregorianToJalali(gy: Int, gm: Int, gd: Int): IntArray {
    val gDays = intArrayOf(0, 31, 59, 90, 120, 151, 181, 212, 243, 273, 304, 334)
    val gy2 = if (gm > 2) gy + 1 else gy
    var days = 355666 + 365 * gy + (gy2 + 3) / 4 - (gy2 + 99) / 100 + (gy2 + 399) / 400 + gd + gDays[gm - 1]
    var jy = -1595 + 33 * (days / 12053)
    days %= 12053
    jy += 4 * (days / 1461)
    days %= 1461
    if (days > 365) {
        jy += (days - 1) / 365
        days = (days - 1) % 365
    }
    val jm = if (days < 186) 1 + days / 31 else 7 + (days - 186) / 30
    val jd = 1 + if (days < 186) days % 31 else (days - 186) % 30
    return intArrayOf(jy, jm, jd)
}

private fun jalaliLeapYear(year: Int): Boolean {
    return Math.floorMod(year, 33) in setOf(1, 5, 9, 13, 17, 22, 26, 30)
}

private fun validJalaliDate(year: Int, month: Int, day: Int): Boolean {
    if (year < 1200 || year > 1600 || month !in 1..12 || day < 1) return false
    val maxDay = when {
        month <= 6 -> 31
        month <= 11 -> 30
        jalaliLeapYear(year) -> 30
        else -> 29
    }
    return day <= maxDay
}

private fun todayJalali(): String {
    val c = java.util.Calendar.getInstance()
    val j = gregorianToJalali(c.get(java.util.Calendar.YEAR), c.get(java.util.Calendar.MONTH) + 1, c.get(java.util.Calendar.DAY_OF_MONTH))
    return "%04d-%02d-%02d".format(Locale.US, j[0], j[1], j[2])
}

class DB(context: android.content.Context) : SQLiteOpenHelper(context, "finance.db", null, 4) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE entries(id INTEGER PRIMARY KEY AUTOINCREMENT, kind TEXT NOT NULL, title TEXT NOT NULL, amount INTEGER NOT NULL, day TEXT NOT NULL, note TEXT)")
        db.execSQL("CREATE INDEX idx_entries_kind_day ON entries(kind, day)")
        db.execSQL("CREATE INDEX idx_entries_title ON entries(kind, title, day)")
        db.execSQL("CREATE TABLE IF NOT EXISTS people(id INTEGER PRIMARY KEY AUTOINCREMENT,name TEXT NOT NULL UNIQUE,phone TEXT,note TEXT)")
        db.execSQL("CREATE TABLE IF NOT EXISTS person_transactions(id INTEGER PRIMARY KEY AUTOINCREMENT,person_id INTEGER NOT NULL,kind TEXT NOT NULL,amount INTEGER NOT NULL,day TEXT NOT NULL,note TEXT)")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_person_tx ON person_transactions(person_id,day,id)")
        db.execSQL("CREATE TABLE IF NOT EXISTS monthly_budgets(month TEXT PRIMARY KEY, amount INTEGER NOT NULL)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            val rows = mutableListOf<Pair<Long, String>>()
            val cursor = db.rawQuery("SELECT id, day FROM entries", null)
            while (cursor.moveToNext()) rows.add(cursor.getLong(0) to cursor.getString(1))
            cursor.close()
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_entries_kind_day ON entries(kind, day)")
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_entries_title ON entries(kind, title, day)")
            rows.forEach { (id, rawDate) ->
                val p = rawDate.split("-")
                if (p.size == 3) {
                    val gy = p[0].toIntOrNull()
                    val gm = p[1].toIntOrNull()
                    val gd = p[2].toIntOrNull()
                    if (gy != null && gm != null && gd != null && gm in 1..12 && gd in 1..31) {
                        try {
                            val check = java.util.GregorianCalendar()
                            check.isLenient = false
                            check.clear()
                            check.set(gy, gm - 1, gd)
                            check.timeInMillis
                            val j = gregorianToJalali(gy, gm, gd)
                            val jalali = "%04d-%02d-%02d".format(Locale.US, j[0], j[1], j[2])
                            db.execSQL("UPDATE entries SET day=? WHERE id=?", arrayOf(jalali, id))
                        } catch (_: IllegalArgumentException) {
                            // Keep invalid legacy dates unchanged.
                        }
                    }
                }
            }
        }
        if (oldVersion < 3) {
            db.execSQL("CREATE TABLE IF NOT EXISTS people(id INTEGER PRIMARY KEY AUTOINCREMENT,name TEXT NOT NULL UNIQUE,phone TEXT,note TEXT)")
            db.execSQL("CREATE TABLE IF NOT EXISTS person_transactions(id INTEGER PRIMARY KEY AUTOINCREMENT,person_id INTEGER NOT NULL,kind TEXT NOT NULL,amount INTEGER NOT NULL,day TEXT NOT NULL,note TEXT)")
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_person_tx ON person_transactions(person_id,day,id)")
        }
        if (oldVersion < 4) {
            db.execSQL("CREATE TABLE IF NOT EXISTS monthly_budgets(month TEXT PRIMARY KEY, amount INTEGER NOT NULL)")
        }
    }

    fun add(kind: String, title: String, amount: Long, day: String, note: String) {
        writableDatabase.execSQL(
            "INSERT INTO entries(kind,title,amount,day,note) VALUES(?,?,?,?,?)",
            arrayOf(kind, title, amount, day, note)
        )
    }

    fun updateEntry(id: Long, title: String, amount: Long, day: String, note: String) {
        writableDatabase.execSQL(
            "UPDATE entries SET title=?, amount=?, day=?, note=? WHERE id=?",
            arrayOf(title, amount, day, note, id)
        )
    }

    fun deleteEntry(id: Long) {
        writableDatabase.execSQL("DELETE FROM entries WHERE id=?", arrayOf(id))
    }

    /** Positive person balances are amounts owed to people; negative balances are amounts owed by people. */
    fun peopleBalanceTotals(): Pair<Long, Long> {
        val c = readableDatabase.rawQuery(
            "SELECT COALESCE(SUM(CASE WHEN balance>0 THEN balance ELSE 0 END),0), " +
                "COALESCE(SUM(CASE WHEN balance<0 THEN -balance ELSE 0 END),0) " +
                "FROM (SELECT p.id, COALESCE(SUM(CASE WHEN t.kind='received' THEN t.amount ELSE -t.amount END),0) balance " +
                "FROM people p LEFT JOIN person_transactions t ON t.person_id=p.id GROUP BY p.id)",
            null
        )
        c.moveToFirst()
        val result = c.getLong(0) to c.getLong(1)
        c.close()
        return result
    }

    fun total(kind: String, month: String? = null): Long {
        val q = if (month == null) "SELECT COALESCE(SUM(amount),0) FROM entries WHERE kind=?"
        else "SELECT COALESCE(SUM(amount),0) FROM entries WHERE kind=? AND substr(day,1,7)=?"
        val c = if (month == null) readableDatabase.rawQuery(q, arrayOf(kind))
        else readableDatabase.rawQuery(q, arrayOf(kind, month))
        c.moveToFirst()
        val value = c.getLong(0)
        c.close()
        return value
    }

    fun budget(month: String): Long? {
        val c = readableDatabase.rawQuery("SELECT amount FROM monthly_budgets WHERE month=?", arrayOf(month))
        val value = if (c.moveToFirst()) c.getLong(0) else null
        c.close()
        return value
    }

    fun saveBudget(month: String, amount: Long) {
        writableDatabase.execSQL("INSERT OR REPLACE INTO monthly_budgets(month,amount) VALUES(?,?)", arrayOf(month, amount))
    }

    fun suggestions(prefix: String): List<String> {
        val c = readableDatabase.rawQuery(
            "SELECT title, MAX(day) d FROM entries WHERE kind='expense' AND title LIKE ? GROUP BY title ORDER BY d DESC LIMIT 8",
            arrayOf("%$prefix%")
        )
        val result = mutableListOf<String>()
        while (c.moveToNext()) result.add(c.getString(0))
        c.close()
        return result
    }

    fun lastAmount(title: String): Long? {
        val c = readableDatabase.rawQuery(
            "SELECT amount FROM entries WHERE kind='expense' AND title=? ORDER BY day DESC,id DESC LIMIT 1",
            arrayOf(title)
        )
        val value = if (c.moveToFirst()) c.getLong(0) else null
        c.close()
        return value
    }

    fun recent(): List<String> {
        val c = readableDatabase.rawQuery("SELECT kind,title,amount,day FROM entries ORDER BY day DESC,id DESC LIMIT 20", null)
        val result = mutableListOf<String>()
        while (c.moveToNext()) {
            result.add("${persianDigits(c.getString(3))}  •  ${c.getString(1)}  •  ${fmt(c.getLong(2))} تومان  •  ${if (c.getString(0) == "income") "واریزی" else "هزینه"}")
        }
        c.close()
        return result
    }

    companion object {
        fun fmt(n: Long) = NumberFormat.getInstance(Locale("fa", "IR")).format(n)
    }
}

class MainActivity : FragmentActivity() {
    private var pendingExport: String = ""
    private val pageHistory = ArrayDeque<() -> Unit>()
    private var currentPage: (() -> Unit)? = null
    private var restoringPage = false
    private var refreshHomeOnResume = false
    private var swipeDownX = 0f
    private var swipeDownY = 0f
    private val exportRequestCode = 7314
    private val backupCreateRequestCode = 7315
    private val backupRestoreRequestCode = 7316
    private lateinit var db: DB
    private lateinit var root: LinearLayout
    private val green get() = FinancePalette.accent
    private val red get() = FinancePalette.danger
    private val success get() = FinancePalette.accent
    private val ink get() = FinancePalette.primary
    private var activeTab = 0
    private val muted get() = FinancePalette.secondary
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        FinancePalette.configure(this)
        db = DB(this)
        window.statusBarColor = FinancePalette.background
        window.navigationBarColor = FinancePalette.background
        window.decorView.systemUiVisibility = if (FinancePalette.isDark) 0 else View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        AppSecurity.requireFingerprint(this) { showHome() }
    }

    private fun registerPage(renderer: () -> Unit) {
        if (!restoringPage) currentPage?.let { pageHistory.addLast(it) }
        currentPage = renderer
        restoringPage = false
    }

    private fun navigateBack() {
        if (pageHistory.isNotEmpty()) {
            val previous = pageHistory.removeLast()
            restoringPage = true
            previous()
        } else finish()
    }

    override fun onResume() {
        super.onResume()
        if (refreshHomeOnResume && ::db.isInitialized) {
            refreshHomeOnResume = false
            restoringPage = true
            showHome()
        }
    }

    override fun onBackPressed() {
        navigateBack()
    }

    override fun dispatchTouchEvent(event: android.view.MotionEvent): Boolean {
        when (event.actionMasked) {
            android.view.MotionEvent.ACTION_DOWN -> {
                swipeDownX = event.x
                swipeDownY = event.y
            }
            android.view.MotionEvent.ACTION_UP -> {
                val dx = event.x - swipeDownX
                val dy = event.y - swipeDownY
                if (dx > dp(90) && dx > kotlin.math.abs(dy) * 1.25f) {
                    navigateBack()
                    return true
                }
            }
        }
        return super.dispatchTouchEvent(event)
    }

    private fun page(): LinearLayout {
        val screen = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            background = android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
                intArrayOf(
                    FinancePalette.background,
                    if (FinancePalette.isDark) android.graphics.Color.rgb(13, 37, 65) else android.graphics.Color.rgb(224, 235, 249),
                    FinancePalette.background
                )
            )
        }
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(dp(18), dp(18), dp(18), dp(12))
            setBackgroundColor(android.graphics.Color.TRANSPARENT)
        }
        val scroll = ScrollView(this).apply {
            setBackgroundColor(android.graphics.Color.TRANSPARENT)
            addView(root)
            layoutParams = LinearLayout.LayoutParams(-1, 0, 1f)
            isFillViewport = true
        }
        screen.addView(scroll)
        screen.addView(bottomNavigation(), LinearLayout.LayoutParams(-1, dp(66)))
        setContentView(screen)
        return root
    }

    private fun bottomNavigation(): View {
        val items = listOf(
            Triple("⌂", "داشبورد", 0),
            Triple("⇄", "تراکنش‌ها", 1),
            Triple("◷", "بودجه", 2),
            Triple("▤", "گزارش‌ها", 3),
            Triple("⚙", "تنظیمات", 4)
        )
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = glassSurfaceDrawable()
            addView(View(this@MainActivity).apply {
                setBackgroundColor(FinancePalette.border)
            }, LinearLayout.LayoutParams(-1, dp(1)))
            addView(LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutDirection = View.LAYOUT_DIRECTION_RTL
                gravity = Gravity.CENTER
                setPadding(dp(5), dp(2), dp(5), dp(2))
                background = glassSurfaceDrawable()
                items.forEach { (icon, label, index) ->
                    val selected = activeTab == index
                    addView(LinearLayout(this@MainActivity).apply {
                        orientation = LinearLayout.VERTICAL
                        gravity = Gravity.CENTER
                        isClickable = true
                        isFocusable = true
                        minimumHeight = dp(44)
                        setPadding(dp(3), dp(3), dp(3), dp(3))
                        background = android.graphics.drawable.GradientDrawable().apply {
                            setColor(if (selected) FinancePalette.accentSoft else android.graphics.Color.TRANSPARENT)
                            cornerRadius = dp(13).toFloat()
                        }
                        setOnClickListener { navigateTab(index) }
                        addView(TextView(this@MainActivity).apply {
                            text = icon
                            textSize = if (selected) 23f else 21f
                            gravity = Gravity.CENTER
                            setTextColor(if (selected) FinancePalette.accent else FinancePalette.mutedIcon)
                        })
                        addView(TextView(this@MainActivity).apply {
                            text = label
                            textSize = 11f
                            gravity = Gravity.CENTER
                            setTypeface(null, if (selected) Typeface.BOLD else Typeface.NORMAL)
                            setTextColor(if (selected) FinancePalette.accent else FinancePalette.mutedIcon)
                        })
                    }, LinearLayout.LayoutParams(0, -1, 1f))
                }
            }, LinearLayout.LayoutParams(-1, 0, 1f))
        }
    }

    private fun glassSurfaceDrawable(): android.graphics.drawable.Drawable =
        android.graphics.drawable.GradientDrawable(
            android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
            if (FinancePalette.isDark)
                intArrayOf(0xE6223D5B.toInt(), 0xD9142942.toInt(), 0xE61A304B.toInt())
            else
                intArrayOf(0xEFFFFFFF.toInt(), 0xDDEAF2FC.toInt(), 0xEFFFFFFF.toInt())
        ).apply {
            cornerRadius = dp(22).toFloat()
            setStroke(dp(1), FinancePalette.border)
        }

    private fun glassCardDrawable(): android.graphics.drawable.Drawable =
        android.graphics.drawable.GradientDrawable(
            android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
            if (FinancePalette.isDark)
                intArrayOf(0xCC2C4D70.toInt(), 0xCC172D48.toInt(), 0xDD10243C.toInt())
            else
                intArrayOf(0xF8FFFFFF.toInt(), 0xE8EAF3FC.toInt(), 0xF8FFFFFF.toInt())
        ).apply {
            cornerRadius = dp(22).toFloat()
            setStroke(dp(1), FinancePalette.border)
        }

    private fun navigateTab(index: Int) {
        when (index) {
            0 -> showHome()
            1 -> showCashFlowMenu()
            2 -> showBudget()
            3 -> showReportsMenu()
            4 -> showMoreMenu()
        }
    }

    private fun showMoreMenu() {
        activeTab = 4
        registerPage { showMoreMenu() }
        page()
        add(text("امکانات", 25f, true, ink))
        add(text("پشتیبان‌گیری و ابزارهای برنامه", 14f, false, muted))
        add(menuTile("♙", "حساب اشخاص", "مدیریت طلب‌ها، بدهی‌ها و گردش هر شخص") {
            refreshHomeOnResume = true
            startActivity(android.content.Intent(this, PersonAccountsActivity::class.java))
        })
        val loanSummary = LoanStore.summary(this)
        add(menuTile("▣", "مدیریت وام‌ها", "مانده ${DB.fmt(loanSummary.remainingAmount)} تومان • ${persianDigits(loanSummary.remainingInstallments.toString())} قسط باقی‌مانده") {
            refreshHomeOnResume = true
            startActivity(android.content.Intent(this, LoanManagementActivity::class.java))
        })
        add(menuTile("↻", "تهیه و بازیابی پشتیبان", "ذخیره یا بازگردانی اطلاعات مالی") { showBackupMenu() })
        add(menuTile("◐", "حالت نمایش", if (FinancePalette.isDark) "حالت تیره فعال است؛ برای تغییر لمس کنید" else "حالت روشن فعال است؛ برای تغییر لمس کنید") {
            FinancePalette.toggle(this)
            window.statusBarColor = FinancePalette.background
            window.navigationBarColor = FinancePalette.background
            window.decorView.systemUiVisibility = if (FinancePalette.isDark) 0 else View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
            showMoreMenu()
        })
        add(menuTile("ⓘ", "درباره برنامه", "اطلاعات نسخه و پشتیبانی") { showAbout() })
    }

    private fun text(s: String, size: Float = 16f, bold: Boolean = false, color: Int = ink): TextView =
        TextView(this).apply {
            text = s
            textSize = size
            setTextColor(color)
            gravity = Gravity.RIGHT
            if (bold) setTypeface(null, Typeface.BOLD)
            setPadding(0, dp(5), 0, dp(5))
        }

    private fun add(v: View, h: Int = -2) {
        root.addView(v, LinearLayout.LayoutParams(-1, h).apply { bottomMargin = dp(8) })
    }

    private fun button(s: String, action: () -> Unit): Button = Button(this).apply {
        text = s
        isAllCaps = false
        textSize = 15f
        minHeight = dp(50)
        setTextColor(FinancePalette.onAccent)
        val shape = android.graphics.drawable.GradientDrawable().apply {
            setColor(green)
            cornerRadius = dp(16).toFloat()
            setStroke(dp(1), FinancePalette.gold)
        }
        background = android.graphics.drawable.RippleDrawable(
            android.content.res.ColorStateList.valueOf(0x22FFFFFF),
            shape,
            null
        )
        minWidth = dp(44)
        setPadding(dp(16), dp(8), dp(16), dp(8))
        setOnClickListener { action() }
    }

    private fun field(hintText: String): EditText = EditText(this).apply {
        hint = hintText
        textSize = 16f
        gravity = Gravity.RIGHT
        setSingleLine(true)
        setPadding(dp(12), dp(7), dp(12), dp(7))
        background = glassSurfaceDrawable()
    }


    private fun exportFinancialReport(asHtml: Boolean) {
        val rows = mutableListOf<List<String>>()
        val c = db.readableDatabase.rawQuery("SELECT kind,title,amount,day,note FROM entries ORDER BY day,id", null)
        while (c.moveToNext()) {
            rows.add(listOf(if (c.getString(0) == "income") "واریزی" else "هزینه", c.getString(1), c.getLong(2).toString(), c.getString(3), c.getString(4).orEmpty()))
        }
        c.close()
        val pc = db.readableDatabase.rawQuery("SELECT p.name,t.kind,t.amount,t.day,t.note FROM person_transactions t JOIN people p ON p.id=t.person_id ORDER BY t.day,t.id", null)
        while (pc.moveToNext()) {
            rows.add(listOf(if (pc.getString(1) == "received") "دریافت از شخص" else "پرداخت به شخص", pc.getString(0), pc.getLong(2).toString(), pc.getString(3), pc.getString(4).orEmpty()))
        }
        pc.close()
        val headers = listOf("نوع تراکنش", "عنوان / شخص", "مبلغ (تومان)", "تاریخ شمسی", "توضیحات")
        pendingExport = if (asHtml) {
            val out = StringBuilder()
            val money = { value: Long -> NumberFormat.getInstance(Locale("fa", "IR")).format(value) + " تومان" }
            out.append("<!doctype html><html lang='fa' dir='rtl'><meta charset='utf-8'><meta name='viewport' content='width=device-width,initial-scale=1'><title>گزارش مالی اشخاص</title>")
            out.append("<style>body{font-family:Tahoma,Arial;margin:20px;color:#202a25;background:#f5f7f6}h1,h2{color:#145a43}.panel{background:white;border:1px solid #dce5df;border-radius:12px;padding:14px;margin:12px 0}.index a{display:block;padding:10px;color:#145a43;text-decoration:none;border-bottom:1px solid #e5ece7}table{border-collapse:collapse;width:100%;margin-top:10px;background:white}th,td{border:1px solid #cbd5ce;padding:9px;text-align:right}th{background:#145a43;color:white}.muted{color:#778078}.back{display:inline-block;margin-top:10px;color:#145a43}</style>")
            out.append("<h1>گزارش مالی مدیریت مالی من</h1><p class='muted'>تمام مبالغ بر اساس تومان است.</p>")
            out.append("<div class='panel index'><h2>فهرست حساب اشخاص</h2>")
            val peopleCursor = db.readableDatabase.rawQuery("SELECT id,name FROM people ORDER BY name", null)
            val peopleList = mutableListOf<Pair<Long, String>>()
            while (peopleCursor.moveToNext()) peopleList.add(peopleCursor.getLong(0) to peopleCursor.getString(1))
            peopleCursor.close()
            if (peopleList.isEmpty()) out.append("<p>هنوز شخصی ثبت نشده است.</p>")
            peopleList.forEach { (personId, personName) ->
                out.append("<a href='#person-").append(personId).append("'>").append(htmlEscape(personName)).append(" — مشاهده حساب</a>")
            }
            out.append("</div>")
            peopleList.forEach { (personId, personName) ->
                var received = 0L
                var paid = 0L
                val tx = db.readableDatabase.rawQuery("SELECT kind,amount,day,note FROM person_transactions WHERE person_id=? ORDER BY day,id", arrayOf(personId.toString()))
                val transactions = mutableListOf<List<String>>()
                while (tx.moveToNext()) {
                    val kind = tx.getString(0)
                    val amount = tx.getLong(1)
                    if (kind == "received") received += amount else paid += amount
                    transactions.add(listOf(if (kind == "received") "دریافت" else "پرداخت", money(amount), persianDigits(tx.getString(2)), tx.getString(3).orEmpty()))
                }
                tx.close()
                val balance = received - paid
                out.append("<section class='panel' id='person-").append(personId).append("'>")
                out.append("<h2>").append(htmlEscape(personName)).append("</h2>")
                out.append("<p>جمع دریافت: ").append(money(received)).append(" | جمع پرداخت: ").append(money(paid)).append("</p>")
                out.append("<p><b>مانده: ").append(money(kotlin.math.abs(balance))).append(" — ")
                    .append(if (balance > 0) "بدهکارم" else if (balance < 0) "طلبکارم" else "تسویه")
                    .append("</b></p>")
                out.append("<table><tr><th>نوع</th><th>مبلغ</th><th>تاریخ شمسی</th><th>شرح</th></tr>")
                if (transactions.isEmpty()) out.append("<tr><td colspan='4'>تراکنشی ثبت نشده است.</td></tr>")
                transactions.forEach { row ->
                    out.append("<tr>")
                    row.forEach { out.append("<td>").append(htmlEscape(it)).append("</td>") }
                    out.append("</tr>")
                }
                out.append("</table><a class='back' href='#top'>بازگشت به فهرست</a></section>")
            }
            out.append("<div id='top'></div><h2>گردش عمومی مالی</h2><table><tr>")
            headers.forEach { out.append("<th>").append(htmlEscape(it)).append("</th>") }
            out.append("</tr>")
            val general = db.readableDatabase.rawQuery("SELECT kind,title,amount,day,note FROM entries ORDER BY day,id", null)
            while (general.moveToNext()) {
                val row = listOf(if (general.getString(0) == "income") "واریزی" else "هزینه", general.getString(1), money(general.getLong(2)), persianDigits(general.getString(3)), general.getString(4).orEmpty())
                out.append("<tr>")
                row.forEach { out.append("<td>").append(htmlEscape(it)).append("</td>") }
                out.append("</tr>")
            }
            general.close()
            out.append("</table></html>").toString()
        } else {
            // Excel-compatible SpreadsheetML 2003 workbook (.xls).
            val out = StringBuilder()
            out.append("<?xml version='1.0' encoding='UTF-8'?>")
            out.append("<?mso-application progid='Excel.Sheet'?>")
            out.append("<Workbook xmlns='urn:schemas-microsoft-com:office:spreadsheet' xmlns:ss='urn:schemas-microsoft-com:office:spreadsheet'>")
            out.append("<Worksheet ss:Name='گزارش مالی'><Table>")
            (listOf(headers) + rows).forEachIndexed { rowIndex, row ->
                out.append("<Row>")
                row.forEachIndexed { columnIndex, value ->
                    out.append("<Cell>")
                    if (rowIndex > 0 && columnIndex == 2 && value.matches(Regex("[0-9]+"))) {
                        out.append("<Data ss:Type='Number'>").append(value).append("</Data>")
                    } else {
                        out.append("<Data ss:Type='String'>").append(htmlEscape(value)).append("</Data>")
                    }
                    out.append("</Cell>")
                }
                out.append("</Row>")
            }
            out.append("</Table></Worksheet></Workbook>").toString()
        }
        val intent = android.content.Intent(android.content.Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(android.content.Intent.CATEGORY_OPENABLE)
            type = if (asHtml) "text/html" else "application/vnd.ms-excel"
            putExtra(android.content.Intent.EXTRA_TITLE, if (asHtml) "gozaresh-mali.html" else "gozaresh-mali.xls")
        }
        startActivityForResult(intent, exportRequestCode)
    }

    private fun htmlEscape(value: String): String =
        value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: android.content.Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == backupCreateRequestCode) {
            if (resultCode == RESULT_OK && data?.data != null) {
                try {
                    val source = getDatabasePath("finance.db")
                    db.writableDatabase.rawQuery("PRAGMA wal_checkpoint(FULL)", null).use { it.moveToFirst() }
                    contentResolver.openOutputStream(data.data!!)?.use { output ->
                        source.inputStream().use { input -> input.copyTo(output) }
                    } ?: throw IllegalStateException("امکان ساخت فایل خروجی وجود ندارد")
                    Toast.makeText(this, "پشتیبان با موفقیت ذخیره شد", Toast.LENGTH_LONG).show()
                } catch (e: Exception) {
                    Toast.makeText(this, "تهیه پشتیبان ناموفق بود: " + e.message, Toast.LENGTH_LONG).show()
                }
            }
            return
        }
        if (requestCode == backupRestoreRequestCode) {
            if (resultCode == RESULT_OK && data?.data != null) restoreBackup(data.data!!)
            return
        }
        if (requestCode == exportRequestCode && resultCode == RESULT_OK && data?.data != null) {
            try {
                contentResolver.openOutputStream(data.data!!)?.use { it.write(pendingExport.toByteArray(Charsets.UTF_8)) }
                Toast.makeText(this, "گزارش با موفقیت ذخیره شد", Toast.LENGTH_LONG).show()
            } catch (e: Exception) {
                Toast.makeText(this, "ذخیره گزارش ناموفق بود: " + e.message, Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun currentMonth() = todayJalali().substring(0, 7)

    private fun menuTile(icon: String, title: String, subtitle: String, action: () -> Unit): View {
        val tile = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(dp(16), dp(12), dp(16), dp(12))
            minimumHeight = dp(92)
            val shape = glassCardDrawable()
            background = android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(FinancePalette.accentTint),
                shape,
                null
            )
            elevation = dp(3).toFloat()
            isClickable = true
            isFocusable = true
            setOnClickListener { action() }
        }
        tile.addView(TextView(this).apply {
            text = icon
            textSize = 26f
            gravity = Gravity.CENTER
            setTextColor(FinancePalette.secondary)
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(FinancePalette.surfaceAlt)
                cornerRadius = dp(17).toFloat()
            }
        }, LinearLayout.LayoutParams(dp(54), dp(54)).apply { marginStart = dp(12) })
        tile.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            addView(text(title, 17f, true, ink).apply { gravity = Gravity.CENTER })
            addView(text(subtitle, 12f, false, muted).apply { gravity = Gravity.CENTER })
        }, LinearLayout.LayoutParams(0, -2, 1f))
        tile.addView(TextView(this).apply {
            text = "‹"
            textSize = 28f
            setTextColor(FinancePalette.goldDeep)
            gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(dp(25), -1))
        return tile
    }

    private fun quickActionTile(icon: String, title: String, subtitle: String, accent: Int, backgroundColor: Int, action: () -> Unit): View {
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(dp(8), dp(8), dp(8), dp(8))
            background = glassCardDrawable()
            elevation = dp(2).toFloat()
            isClickable = true
            isFocusable = true
            setOnClickListener { action() }
            addView(LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                addView(text(title, 15f, true, accent).apply { gravity = Gravity.CENTER })
                addView(text(subtitle, 10f, false, muted).apply { gravity = Gravity.CENTER })
            }, LinearLayout.LayoutParams(0, -2, 1f))
            addView(TextView(this@MainActivity).apply {
                text = icon
                textSize = 18f
                gravity = Gravity.CENTER
                setTextColor(FinancePalette.onAccent)
                background = android.graphics.drawable.GradientDrawable().apply {
                    setColor(accent)
                    cornerRadius = dp(13).toFloat()
                }
            }, LinearLayout.LayoutParams(dp(29), dp(29)))
        }
    }

    private fun showHome() {
        activeTab = 0
        if (!restoringPage) {
            pageHistory.clear()
            currentPage = null
        }
        registerPage { showHome() }
        page()

        // Header
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(2), 0, dp(8))
        }
        header.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_launcher)
            contentDescription = "لوگوی مدیریت مالی"
        }, LinearLayout.LayoutParams(dp(48), dp(48)).apply { marginEnd = dp(11) })
        header.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(text("مدیریت مالی", 21f, true, FinancePalette.primary))
            addView(text(todayJalali().let { persianDigits(it) }, 12f, false, FinancePalette.secondary))
        }, LinearLayout.LayoutParams(0, -2, 1f))
        header.addView(TextView(this).apply {
            text = "♧"
            textSize = 22f
            gravity = Gravity.CENTER
            setTextColor(FinancePalette.primary)
            background = roundedBackground(FinancePalette.white, dp(14))
            isClickable = true
            setOnClickListener {
                Toast.makeText(this@MainActivity, "اعلان جدیدی وجود ندارد", Toast.LENGTH_SHORT).show()
            }
        }, LinearLayout.LayoutParams(dp(44), dp(44)))
        add(header)

        val month = currentMonth()
        val monthIncome = db.total("income", month)
        val monthExpense = db.total("expense", month)
        val balance = db.total("income") - db.total("expense")
        add(dashboardBalanceCard(balance, monthIncome, monthExpense))

        // Person balances: positive total is payable; negative total is receivable.
        val peopleTotals = db.peopleBalanceTotals()
        val peopleRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        peopleRow.addView(peopleSummaryCard(
            "طلب من از اشخاص", "طلبکارم", peopleTotals.second,
            FinancePalette.accentSoft, FinancePalette.accent
        ), LinearLayout.LayoutParams(0, dp(112), 1f).apply { marginEnd = dp(5) })
        peopleRow.addView(peopleSummaryCard(
            "بدهی من به اشخاص", "بدهکارم", peopleTotals.first,
            FinancePalette.dangerSoft, FinancePalette.danger
        ), LinearLayout.LayoutParams(0, dp(112), 1f).apply { marginStart = dp(5) })
        add(peopleRow)

        val loanSummary = LoanStore.summary(this)
        add(menuTile("▣", "مدیریت وام‌ها",
            "مانده وام‌ها: ${DB.fmt(loanSummary.remainingAmount)} تومان  •  ${persianDigits(loanSummary.remainingInstallments.toString())} قسط باقی‌مانده") {
            refreshHomeOnResume = true
            startActivity(android.content.Intent(this, LoanManagementActivity::class.java))
        })

        add(text("دسترسی سریع", 18f, true, FinancePalette.primary))
        val firstActions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        firstActions.addView(quickActionTile("＋", "ثبت واریزی", "افزودن درآمد",
            FinancePalette.accent, FinancePalette.accentSoft) { showEntry("income") },
            LinearLayout.LayoutParams(0, dp(78), 1f).apply { marginEnd = dp(5) })
        firstActions.addView(quickActionTile("−", "ثبت هزینه", "افزودن مخارج",
            FinancePalette.danger, FinancePalette.dangerSoft) { showEntry("expense") },
            LinearLayout.LayoutParams(0, dp(78), 1f).apply { marginStart = dp(5) })
        add(firstActions)

        val secondActions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        secondActions.addView(quickActionTile("♙", "حساب اشخاص", "طلب و بدهی",
            FinancePalette.accent, FinancePalette.accentSoft) {
            refreshHomeOnResume = true
            startActivity(android.content.Intent(this, PersonAccountsActivity::class.java))
        }, LinearLayout.LayoutParams(0, dp(78), 1f).apply { marginEnd = dp(5) })
        secondActions.addView(quickActionTile("◷", "بودجه", "کنترل هزینه ماه",
            FinancePalette.goldDeep, FinancePalette.goldSoft) { showBudget() },
            LinearLayout.LayoutParams(0, dp(78), 1f).apply { marginStart = dp(5) })
        add(secondActions)

        add(text("آخرین تراکنش‌ها", 18f, true, FinancePalette.primary))
        val recent = db.recent()
        if (recent.isEmpty()) {
            val empty = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(16), dp(23), dp(16), dp(23))
                background = roundedBackground(FinancePalette.white, dp(20))
                addView(TextView(this@MainActivity).apply {
                    text = "▤"
                    textSize = 31f
                    gravity = Gravity.CENTER
                    setTextColor(FinancePalette.accent)
                    background = roundedBackground(FinancePalette.accentSoft, dp(30))
                    setPadding(dp(12), dp(7), dp(12), dp(7))
                })
                addView(text("هنوز تراکنشی ثبت نشده", 14f, true, FinancePalette.primary).apply {
                    gravity = Gravity.CENTER
                    setPadding(0, dp(10), 0, dp(3))
                })
                addView(text("اولین واریزی یا هزینه خود را ثبت کنید", 12f, false, FinancePalette.secondary).apply {
                    gravity = Gravity.CENTER
                })
            }
            add(empty)
        } else {
            recent.take(5).forEach { item ->
                val row = TextView(this).apply {
                    text = item
                    textSize = 13f
                    setTextColor(FinancePalette.primary)
                    gravity = Gravity.RIGHT or Gravity.CENTER_VERTICAL
                    setPadding(dp(13), dp(13), dp(13), dp(13))
                    background = roundedBackground(FinancePalette.white, dp(15))
                }
                add(row)
            }
        }

        // Quick add action, visually styled as a compact gold floating control.
        val quickAdd = TextView(this).apply {
            text = "+"
            textSize = 30f
            gravity = Gravity.CENTER
            setTextColor(FinancePalette.onAccent)
            background = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.OVAL
                setColor(FinancePalette.gold)
            }
            elevation = dp(6).toFloat()
            isClickable = true
            isFocusable = true
            contentDescription = "ثبت سریع تراکنش"
            setOnClickListener {
                AlertDialog.Builder(this@MainActivity)
                    .setTitle("ثبت تراکنش جدید")
                    .setItems(arrayOf("ثبت واریزی", "ثبت هزینه")) { _, which ->
                        showEntry(if (which == 0) "income" else "expense")
                    }
                    .setNegativeButton("انصراف", null)
                    .show()
            }
        }
        root.addView(quickAdd, LinearLayout.LayoutParams(dp(58), dp(58)).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            topMargin = dp(2)
            bottomMargin = dp(8)
        })

        add(text("اطلاعات روی همین گوشی ذخیره می‌شوند.", 11f, false, FinancePalette.secondary))
    }

    private fun roundedBackground(color: Int, radius: Int): android.graphics.drawable.GradientDrawable {
        return android.graphics.drawable.GradientDrawable().apply {
            setColor(color)
            cornerRadius = radius.toFloat()
        }
    }

    private fun dashboardBalanceCard(balance: Long, income: Long, expense: Long): View {
        // Approved dashboard treatment: warm ivory balance card, dark title and
        // prominent forest-green total. Keep the existing data and calculations.
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(dp(19), dp(18), dp(19), dp(17))
            background = android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
                if (FinancePalette.isDark)
                    intArrayOf(0xEE315A83.toInt(), 0xDD1D3D60.toInt(), 0xEE122B47.toInt())
                else
                    intArrayOf(0xF8FFFFFF.toInt(), 0xF0E7F1FC.toInt(), 0xF8FFFFFF.toInt())
            ).apply {
                cornerRadius = dp(26).toFloat()
                setStroke(dp(1), FinancePalette.goldBorder)
            }
            elevation = dp(5).toFloat()
        }
        panel.addView(TextView(this).apply {
            text = "◈   مانده کل تا امروز"
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            setTextColor(FinancePalette.primary)
            gravity = Gravity.RIGHT
        })
        panel.addView(TextView(this).apply {
            text = DB.fmt(balance)
            textSize = 32f
            setTypeface(null, Typeface.BOLD)
            setTextColor(if (FinancePalette.isDark) 0xFFFFFFFF.toInt() else 0xFF17365D.toInt())
            fontFeatureSettings = "\"tnum\""
            gravity = Gravity.RIGHT
            setPadding(0, dp(7), 0, 0)
            maxLines = 1
        })
        panel.addView(TextView(this).apply {
            text = "تومان"
            textSize = 12f
            setTextColor(FinancePalette.goldDeep)
            gravity = Gravity.RIGHT
            setPadding(0, 0, 0, dp(14))
        })
        val stats = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        fun stat(title: String, value: Long, symbol: String): View {
            return LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(11), dp(9), dp(11), dp(9))
                background = android.graphics.drawable.GradientDrawable(
                    android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
                    if (FinancePalette.isDark) intArrayOf(0x663B638D, 0x55304F72)
                    else intArrayOf(0xCCFFFFFF.toInt(), 0xBBDDEAF8.toInt())
                ).apply {
                    cornerRadius = dp(16).toFloat()
                    setStroke(dp(1), FinancePalette.border)
                }
                addView(TextView(this@MainActivity).apply {
                    text = "$symbol  $title"
                    textSize = 11f
                    setTextColor(FinancePalette.secondary)
                    gravity = Gravity.RIGHT
                })
                addView(TextView(this@MainActivity).apply {
                    text = DB.fmt(value)
                    textSize = 17f
                    setTypeface(null, Typeface.BOLD)
                    setTextColor(FinancePalette.primary)
                    fontFeatureSettings = "\"tnum\""
                    gravity = Gravity.RIGHT
                    setPadding(0, dp(5), 0, 0)
                })
                addView(TextView(this@MainActivity).apply {
                    text = "تومان"
                    textSize = 10f
                    setTextColor(FinancePalette.goldDeep)
                    gravity = Gravity.RIGHT
                })
            }
        }
        stats.addView(stat("واریزی ماه", income, "↓"),
            LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(5) })
        stats.addView(stat("هزینه ماه", expense, "↑"),
            LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(5) })
        panel.addView(stats)
        return panel
    }

    private fun homeSummaryCard(title: String, value: Long, bg: Int, accent: Int, icon: String): View {
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(dp(18), dp(12), dp(18), dp(12))
            background = glassCardDrawable()
            elevation = dp(4).toFloat()
        }
        panel.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            addView(text(title, 16f, true, FinancePalette.primary))
            addView(text("${DB.fmt(value)} تومان", 27f, true, accent))
        }, LinearLayout.LayoutParams(0, -2, 1f))
        panel.addView(TextView(this).apply {
            text = icon
            textSize = 25f
            gravity = Gravity.CENTER
            setTextColor(accent)
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(FinancePalette.goldSoft)
                cornerRadius = dp(14).toFloat()
            }
        }, LinearLayout.LayoutParams(dp(58), dp(58)))
        return panel
    }

    private fun showCashFlowMenu() {
        activeTab = 1
        registerPage { showCashFlowMenu() }
        page()
        add(text("مدیریت دخل و خرج", 26f, true, green))
        add(text("مشاهده، اصلاح و حذف سوابق واریزی‌ها و هزینه‌ها", 14f, false, muted))
        add(menuTile("✎", "مدیریت واریزی‌ها", "مشاهده، اصلاح و حذف دریافت‌ها") { showEntryList("income") })
        add(menuTile("✎", "مدیریت هزینه‌ها", "مشاهده، اصلاح و حذف هزینه‌ها") { showEntryList("expense") })
        add(button("بازگشت به صفحه اصلی") { showHome() })
    }

    private fun showBudget() {
        activeTab = 2
        registerPage { showBudget() }
        page()
        val month = currentMonth()
        val spent = db.total("expense", month)
        val income = db.total("income", month)
        val limit = db.budget(month)
        add(text("بودجه ماهانه", 26f, true, green))
        add(text("برنامه‌ریزی هزینه‌ها و کنترل مخارج ماه جاری", 14f, false, muted))
        add(card("درآمد این ماه", income, FinancePalette.accentSoft, success, green))
        add(card("هزینه این ماه", spent, FinancePalette.dangerSoft, red, red))
        if (limit == null || limit <= 0L) {
            add(text("هنوز سقف هزینه‌ای برای این ماه تعیین نشده است.", 15f, false, muted))
        } else {
            val remaining = limit - spent
            add(card("سقف بودجه ماه", limit, FinancePalette.goldSoft, FinancePalette.gold, ink))
            add(card(if (remaining >= 0) "مانده بودجه" else "بیشتر از بودجه", kotlin.math.abs(remaining), if (remaining >= 0) FinancePalette.accentSoft else FinancePalette.dangerSoft, if (remaining >= 0) success else red, ink))
            val progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
                max = 100
                progress = ((spent.toDouble() / limit.toDouble()) * 100).toInt().coerceIn(0, 100)
                progressTintList = android.content.res.ColorStateList.valueOf(if (spent > limit) red else success)
                progressBackgroundTintList = android.content.res.ColorStateList.valueOf(FinancePalette.border)
            }
            add(text("میزان مصرف بودجه: ${((spent.toDouble() / limit.toDouble()) * 100).toInt().coerceAtLeast(0)}٪", 14f, true, muted))
            add(progress, dp(12))
        }
        add(text("تعیین یا اصلاح سقف هزینه ماه", 17f, true, ink))
        val amount = field("مبلغ بودجه به تومان").apply {
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
            enableThousandsGrouping()
            if (limit != null) setText(limit.toString())
        }
        add(amount)
        add(button("ذخیره بودجه") {
            val value = latinDigits(amount.text.toString()).replace(Regex("[^0-9]"), "").toLongOrNull()
            if (value == null || value <= 0L) {
                Toast.makeText(this, "مبلغ بودجه معتبر وارد کنید", Toast.LENGTH_SHORT).show()
            } else {
                db.saveBudget(month, value)
                Toast.makeText(this, "بودجه این ماه ذخیره شد", Toast.LENGTH_SHORT).show()
                showBudget()
            }
        })
        if (limit != null) add(button("حذف بودجه این ماه") {
            AlertDialog.Builder(this).setTitle("حذف بودجه")
                .setMessage("سقف بودجه این ماه حذف شود؟")
                .setNegativeButton("انصراف", null)
                .setPositiveButton("حذف") { _, _ ->
                    db.writableDatabase.execSQL("DELETE FROM monthly_budgets WHERE month=?", arrayOf(month))
                    showBudget()
                }.show()
        })
    }

    private fun showReportsMenu() {
        activeTab = 3
        registerPage { showReportsMenu() }
        page()
        add(text("گزارش اشخاص و گزارش‌ها", 25f, true, green))
        add(text("دسترسی یکپارچه به گزارش‌های مالی", 14f, false, muted))
        add(menuTile("▦", "گزارش مالی ماهانه", "جمع‌بندی عملکرد ماه جاری") { showReport() })
        add(menuTile("▤", "گزارش جامع و گردش مالی", "مرور کامل تراکنش‌ها و مانده‌ها") { showComprehensiveReport() })
        add(menuTile("▧", "خروجی Excel", "ذخیره گزارش در قالب فایل اکسل") { exportFinancialReport(false) })
        add(menuTile("▧", "خروجی HTML", "ساخت گزارش قابل مشاهده در مرورگر") { exportFinancialReport(true) })
        add(button("بازگشت به صفحه اصلی") { showHome() })
    }

    private fun peopleSummaryCard(title: String, status: String, amount: Long, bg: Int, accent: Int): View {
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), dp(11), dp(10), dp(11))
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(bg)
                cornerRadius = dp(15).toFloat()
                setStroke(dp(1), accent)
            }
        }
        panel.addView(TextView(this).apply {
            text = title
            textSize = 12f
            setTextColor(accent)
            gravity = Gravity.RIGHT
            setTypeface(null, Typeface.BOLD)
            maxLines = 2
        })
        panel.addView(TextView(this).apply {
            text = DB.fmt(amount) + " تومان"
            textSize = 17f
            fontFeatureSettings = "\"tnum\""
            setTextColor(accent)
            gravity = Gravity.RIGHT
            setTypeface(null, Typeface.BOLD)
            maxLines = 1
        })
        panel.addView(TextView(this).apply {
            text = status
            textSize = 11f
            setTextColor(accent)
            gravity = Gravity.RIGHT
        })
        return panel
    }

    private fun showBackupMenu() {
        activeTab = 4
        registerPage { showBackupMenu() }
        page()
        add(text("تهیه و بازیابی پشتیبان", 25f, true, green))
        add(text("از تمام اطلاعات مالی و حساب اشخاص یک فایل پشتیبان تهیه کنید یا نسخه قبلی را بازیابی کنید.", 14f, false, muted))
        add(menuTile("⬇", "تهیه فایل پشتیبان", "ذخیره یک نسخه از اطلاعات فعلی گوشی") {
            val intent = android.content.Intent(android.content.Intent.ACTION_CREATE_DOCUMENT).apply {
                addCategory(android.content.Intent.CATEGORY_OPENABLE)
                type = "application/octet-stream"
                putExtra(android.content.Intent.EXTRA_TITLE, "modiriat-mali-backup-" + todayJalali() + ".db")
            }
            startActivityForResult(intent, backupCreateRequestCode)
        })
        add(menuTile("⬆", "بازیابی از فایل پشتیبان", "جایگزینی اطلاعات فعلی با نسخه انتخاب‌شده") {
            AlertDialog.Builder(this)
                .setTitle("بازیابی پشتیبان")
                .setMessage("با بازیابی، اطلاعات فعلی برنامه با اطلاعات فایل پشتیبان جایگزین می‌شود. پیش از ادامه، از اطلاعات فعلی نیز پشتیبان بگیرید. ادامه می‌دهید؟")
                .setNegativeButton("انصراف", null)
                .setPositiveButton("انتخاب فایل") { _, _ ->
                    val intent = android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT).apply {
                        addCategory(android.content.Intent.CATEGORY_OPENABLE)
                        type = "*/*"
                    }
                    startActivityForResult(intent, backupRestoreRequestCode)
                }.show()
        })
        add(button("بازگشت به صفحه اصلی") { showHome() })
    }

    private fun restoreBackup(uri: android.net.Uri) {
        val temp = File(cacheDir, "finance-restore-check.db")
        var databaseClosed = false
        try {
            contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(temp).use { output -> input.copyTo(output) }
            } ?: throw IllegalStateException("خواندن فایل انتخاب‌شده ممکن نیست")
            val checkDb = SQLiteDatabase.openDatabase(temp.absolutePath, null, SQLiteDatabase.OPEN_READONLY)
            val integrity = checkDb.rawQuery("PRAGMA integrity_check", null).use { c ->
                c.moveToFirst() && c.getString(0) == "ok"
            }
            val tables = mutableSetOf<String>()
            checkDb.rawQuery("SELECT name FROM sqlite_master WHERE type='table'", null).use { c ->
                while (c.moveToNext()) tables.add(c.getString(0))
            }
            checkDb.close()
            if (!integrity || !tables.containsAll(setOf("entries", "people", "person_transactions"))) {
                throw IllegalArgumentException("این فایل، پشتیبان معتبر برنامه مدیریت مالی من نیست")
            }
            db.close()
            databaseClosed = true
            val databaseFile = getDatabasePath("finance.db")
            File(databaseFile.path + "-wal").delete()
            File(databaseFile.path + "-shm").delete()
            temp.copyTo(databaseFile, overwrite = true)
            temp.delete()
            db = DB(this)
            Toast.makeText(this, "اطلاعات با موفقیت بازیابی شد", Toast.LENGTH_LONG).show()
            pageHistory.clear()
            restoringPage = true
            showHome()
        } catch (e: Exception) {
            temp.delete()
            if (databaseClosed) db = DB(this)
            Toast.makeText(this, "بازیابی انجام نشد: " + (e.message ?: "خطای نامشخص"), Toast.LENGTH_LONG).show()
        }
    }

    private fun showAbout() {
        activeTab = 4
        registerPage { showAbout() }
        page()
        add(text("درباره ما", 27f, true, green))
        add(text("مدیریت مالی من", 21f, true, ink))
        add(text("راهکاری ساده و حرفه‌ای برای مدیریت دریافت‌ها، هزینه‌ها، حساب اشخاص و گزارش‌های مالی روزانه.", 15f, false, muted))
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(18))
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(FinancePalette.surface)
                cornerRadius = dp(18).toFloat()
                setStroke(dp(1), FinancePalette.goldBorder)
            }
        }
        panel.addView(text("توسعه‌دهنده و پشتیبان", 14f, false, muted))
        panel.addView(text("شرکت ترنج رایانه اسپادانا", 20f, true, green))
        panel.addView(text("کسری یاراحمدی", 18f, true, ink))
        panel.addView(text("شماره تماس: 09202209190", 16f, false, ink).apply {
            setOnClickListener {
                try { startActivity(android.content.Intent(android.content.Intent.ACTION_DIAL, android.net.Uri.parse("tel:09202209190"))) }
                catch (_: Exception) { Toast.makeText(this@MainActivity, "امکان باز کردن شماره‌گیر وجود ندارد", Toast.LENGTH_SHORT).show() }
            }
        })
        panel.addView(text("ایمیل: torangrayaneh@gmail.com", 16f, false, ink).apply {
            setOnClickListener {
                try {
                    val intent = android.content.Intent(android.content.Intent.ACTION_SENDTO, android.net.Uri.parse("mailto:torangrayaneh@gmail.com"))
                    intent.putExtra(android.content.Intent.EXTRA_SUBJECT, "پشتیبانی مدیریت مالی من")
                    startActivity(intent)
                } catch (_: Exception) { Toast.makeText(this@MainActivity, "برنامه ایمیل در دسترس نیست", Toast.LENGTH_SHORT).show() }
            }
        })
        add(panel)
        add(text("ترنج رایانه اسپادانا • طراحی و توسعه نرم‌افزارهای کاربردی", 13f, false, muted))
        add(button("تماس با پشتیبانی") {
            try { startActivity(android.content.Intent(android.content.Intent.ACTION_DIAL, android.net.Uri.parse("tel:09202209190"))) }
            catch (_: Exception) { Toast.makeText(this, "امکان باز کردن شماره‌گیر وجود ندارد", Toast.LENGTH_SHORT).show() }
        })
        add(button("ارسال ایمیل") {
            try { startActivity(android.content.Intent(android.content.Intent.ACTION_SENDTO, android.net.Uri.parse("mailto:torangrayaneh@gmail.com"))) }
            catch (_: Exception) { Toast.makeText(this, "برنامه ایمیل در دسترس نیست", Toast.LENGTH_SHORT).show() }
        })
        add(button("بازگشت به صفحه اصلی") { showHome() })
    }

    private fun card(label: String, value: Long, bg: Int, valueColor: Int = ink, labelColor: Int = muted): View {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(10), dp(14), dp(10))
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(bg)
                cornerRadius = dp(16).toFloat()
                setStroke(dp(1), FinancePalette.border)
            }
        }
        box.addView(text(label, 14f, true, labelColor))
        box.addView(text("${DB.fmt(value)} تومان", 23f, true, valueColor).apply {
            fontFeatureSettings = "\"tnum\""
        })
        return box
    }

    private fun showEntryList(kind: String) {
        activeTab = 1
        registerPage { showEntryList(kind) }
        page()
        val income = kind == "income"
        add(text(if (income) "مدیریت دریافت‌ها" else "مدیریت پرداخت‌ها", 25f, true, green))
        add(text("برای هر مورد می‌توانید اطلاعات را اصلاح یا حذف کنید.", 13f, false, muted))
        val c = db.readableDatabase.rawQuery(
            "SELECT id,title,amount,day,note FROM entries WHERE kind=? ORDER BY day DESC,id DESC",
            arrayOf(kind)
        )
        val rows = mutableListOf<Triple<Long, String, Long>>()
        val details = mutableListOf<Pair<String, String>>()
        while (c.moveToNext()) {
            rows.add(Triple(c.getLong(0), c.getString(1), c.getLong(2)))
            details.add(c.getString(3) to c.getString(4).orEmpty())
        }
        c.close()
        if (rows.isEmpty()) {
            add(text(if (income) "هنوز دریافتی ثبت نشده است." else "هنوز پرداختی ثبت نشده است.", 14f, false, muted))
        } else {
            rows.forEachIndexed { index, row ->
                val panel = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(12), dp(10), dp(12), dp(10))
                    background = android.graphics.drawable.GradientDrawable().apply {
                        setColor(FinancePalette.surface)
                        cornerRadius = dp(14).toFloat()
                        setStroke(dp(1), FinancePalette.border)
                    }
                }
                panel.addView(text(row.second, 16f, true))
                panel.addView(text("${persianDigits(details[index].first)}  •  ${DB.fmt(row.third)} تومان", 14f, false, muted))
                if (details[index].second.isNotBlank()) panel.addView(text(details[index].second, 12f, false, muted))
                val actions = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutDirection = View.LAYOUT_DIRECTION_RTL
                }
                val edit = button("ویرایش") { showEditEntry(row.first, kind) }
                val delete = button("حذف") {
                    android.app.AlertDialog.Builder(this@MainActivity)
                        .setTitle("حذف تراکنش")
                        .setMessage("آیا از حذف «${row.second}» به مبلغ ${DB.fmt(row.third)} تومان مطمئن هستید؟")
                        .setNegativeButton("انصراف", null)
                        .setPositiveButton("حذف") { _, _ ->
                            db.deleteEntry(row.first)
                            Toast.makeText(this@MainActivity, "تراکنش حذف شد و مانده‌ها به‌روزرسانی شدند", Toast.LENGTH_SHORT).show()
                            showEntryList(kind)
                        }.show()
                }
                actions.addView(edit, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(4) })
                actions.addView(delete, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(4) })
                panel.addView(actions)
                add(panel)
            }
        }
        add(button("بازگشت") { showCashFlowMenu() })
    }

    private fun showEditEntry(id: Long, kind: String) {
        val c = db.readableDatabase.rawQuery(
            "SELECT title,amount,day,note FROM entries WHERE id=? AND kind=?",
            arrayOf(id.toString(), kind)
        )
        if (!c.moveToFirst()) {
            c.close()
            Toast.makeText(this, "تراکنش پیدا نشد", Toast.LENGTH_SHORT).show()
            showEntryList(kind)
            return
        }
        val oldTitle = c.getString(0)
        val oldAmount = c.getLong(1)
        val oldDay = c.getString(2)
        val oldNote = c.getString(3).orEmpty()
        c.close()

        registerPage { showEditEntry(id, kind) }
        page()
        add(text(if (kind == "income") "اصلاح دریافت" else "اصلاح پرداخت", 25f, true, green))
        val title = field("عنوان").apply { setText(oldTitle) }
        val amount = field("مبلغ به تومان").apply {
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
            enableThousandsGrouping()
            setText(oldAmount.toString())
        }
        val day = field("تاریخ شمسی YYYY-MM-DD").apply { setText(persianDigits(oldDay)) }
        val note = field("توضیحات (اختیاری)").apply { setText(oldNote) }
        add(text("عنوان", 13f, false, muted)); add(title)
        add(text("مبلغ", 13f, false, muted)); add(amount)
        add(text("تاریخ شمسی", 13f, false, muted)); add(day)
        add(text("توضیحات", 13f, false, muted)); add(note)
        add(button("ذخیره تغییرات") {
            val titleValue = title.text.toString().trim()
            val amountValue = latinDigits(amount.text.toString()).replace(Regex("[^0-9]"), "").toLongOrNull()
            val dateValue = latinDigits(day.text.toString()).trim()
            val parts = dateValue.split("-")
            val validDate = if (parts.size == 3 && parts.all { it.isNotEmpty() }) {
                val y = parts[0].toIntOrNull(); val m = parts[1].toIntOrNull(); val d = parts[2].toIntOrNull()
                y != null && m != null && d != null && parts[0].length == 4 &&
                    parts[1].length in 1..2 && parts[2].length in 1..2 && validJalaliDate(y, m, d)
            } else false
            if (titleValue.isEmpty() || amountValue == null || amountValue <= 0 || !validDate) {
                Toast.makeText(this, "عنوان، مبلغ معتبر و تاریخ شمسی صحیح را وارد کنید", Toast.LENGTH_LONG).show()
            } else {
                val normalizedDate = "%04d-%02d-%02d".format(
                    Locale.US, parts[0].toInt(), parts[1].toInt(), parts[2].toInt()
                )
                db.updateEntry(id, titleValue, amountValue, normalizedDate, note.text.toString())
                Toast.makeText(this, "تغییرات ذخیره شد و گزارش‌ها به‌روزرسانی شدند", Toast.LENGTH_SHORT).show()
                showEntryList(kind)
            }
        })
        add(button("انصراف") { showEntryList(kind) })
    }

    private fun showEntry(kind: String) {
        activeTab = 1
        registerPage { showEntry(kind) }
        page()
        val income = kind == "income"
        add(text(if (income) "ثبت واریزی" else "ثبت هزینه", 24f, true, green))
        val title = field(if (income) "عنوان واریزی" else "عنوان هزینه (مثلاً کرایه تاکسی)")
        val amount = field("مبلغ به تومان").apply { inputType = android.text.InputType.TYPE_CLASS_NUMBER; enableThousandsGrouping() }
        val day = field("تاریخ شمسی YYYY-MM-DD (مثلاً ${persianDigits(todayJalali())})").apply { setText(persianDigits(todayJalali())) }
        val note = field("توضیحات (اختیاری)")
        add(text("عنوان", 13f, false, muted)); add(title)
        val suggestion = TextView(this).apply { textSize = 13f; setTextColor(green); gravity = Gravity.RIGHT }
        if (!income) {
            add(suggestion)
            title.addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    val entered = s?.toString().orEmpty()
                    val matches = if (entered.isBlank()) emptyList() else db.suggestions(entered)
                    suggestion.text = if (matches.isEmpty()) "" else "پیشنهادها: " + matches.joinToString("، ")
                    val last = if (entered.isBlank()) null else db.lastAmount(entered)
                    if (last != null && amount.text.isNullOrBlank()) amount.setText(last.toString())
                }
                override fun afterTextChanged(s: Editable?) {}
            })
        }
        add(text("مبلغ", 13f, false, muted)); add(amount)
        add(text("تاریخ شمسی", 13f, false, muted)); add(day)
        add(text("توضیحات", 13f, false, muted)); add(note)
        add(button("ذخیره") {
            val titleValue = title.text.toString().trim()
            val amountValue = latinDigits(amount.text.toString()).replace(Regex("[^0-9]"), "").trim().toLongOrNull()
            val dateValue = latinDigits(day.text.toString()).trim()
            val parts = dateValue.split("-")
            val validDate = if (parts.size == 3 && parts.all { it.isNotEmpty() }) {
                val y = parts[0].toIntOrNull(); val m = parts[1].toIntOrNull(); val d = parts[2].toIntOrNull()
                y != null && m != null && d != null && parts[0].length == 4 && parts[1].length in 1..2 && parts[2].length in 1..2 && validJalaliDate(y, m, d)
            } else false
            if (titleValue.isEmpty() || amountValue == null || amountValue <= 0 || !validDate) {
                Toast.makeText(this, "عنوان، مبلغ معتبر و تاریخ شمسی صحیح را وارد کنید (YYYY-MM-DD)", Toast.LENGTH_LONG).show()
            } else {
                val normalizedDate = parts.joinToString("-") { it.toInt().toString().padStart(2, '0') }.let {
                    val p = it.split("-"); "${p[0].padStart(4, '0')}-${p[1]}-${p[2]}"
                }
                db.add(kind, titleValue, amountValue, normalizedDate, note.text.toString())
                Toast.makeText(this, "اطلاعات ذخیره شد", Toast.LENGTH_SHORT).show()
                showHome()
            }
        })
        add(button("بازگشت") { showHome() })
    }

    private fun showComprehensiveReport() {
        activeTab = 3
        registerPage { showComprehensiveReport() }
        page()
        add(text("گزارش جامع مالی", 25f, true, green))
        add(text("خلاصه عملکرد مالی و گردش ثبت‌شده", 13f, false, muted))
        val month = currentMonth()
        val monthIncome = db.total("income", month)
        val monthExpense = db.total("expense", month)
        val allIncome = db.total("income")
        val allExpense = db.total("expense")
        add(card("واریزی این ماه", monthIncome, FinancePalette.accentSoft))
        add(card("هزینه این ماه", monthExpense, FinancePalette.dangerSoft))
        add(card("مانده این ماه", monthIncome - monthExpense, FinancePalette.blueSoft))
        add(card("مجموع کل واریزی‌ها", allIncome, FinancePalette.accentSoft))
        add(card("مجموع کل هزینه‌ها", allExpense, FinancePalette.dangerSoft))
        add(card("مانده کل", allIncome - allExpense, FinancePalette.blueSoft))
        add(text("آخرین گردش مالی", 19f, true))
        val c = db.readableDatabase.rawQuery(
            "SELECT kind,title,amount,day,note FROM entries ORDER BY day DESC,id DESC LIMIT 50", null
        )
        if (!c.moveToFirst()) add(text("تراکنشی ثبت نشده است.", 14f, false, muted))
        else do {
            val kind = c.getString(0)
            val title = c.getString(1)
            val amount = c.getLong(2)
            val day = c.getString(3)
            val note = c.getString(4).orEmpty()
            add(text((if (kind == "income") "واریزی" else "هزینه") + " • " + title, 15f, true))
            add(text(persianDigits(day) + "  |  " + DB.fmt(amount) + " تومان" +
                if (note.isNotBlank()) "  |  " + note else "", 13f, false, muted))
        } while (c.moveToNext())
        c.close()
        add(button("مشاهده گزارش جامع اشخاص") {
            startActivity(android.content.Intent(this, PersonAccountsActivity::class.java))
        })
        add(button("بازگشت به صفحه اصلی") { showHome() })
    }

    private fun showReport() {
        activeTab = 3
        registerPage { showReport() }
        page()
        add(text("گزارش ماهانه", 24f, true, green))
        val month = field("ماه شمسی YYYY-MM (مثلاً ${persianDigits(currentMonth())})").apply { setText(persianDigits(currentMonth())) }
        add(text("ماه موردنظر", 14f, false, muted)); add(month)
        val result = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        add(result)
        fun update() {
            result.removeAllViews()
            val normalized = latinDigits(month.text.toString()).trim()
            val parts = normalized.split("-")
            val valid = parts.size == 2 && parts[0].length == 4 && (parts[1].toIntOrNull()?.let { it in 1..12 } == true)
            if (!valid) {
                result.addView(text("ماه را به صورت شمسی YYYY-MM وارد کنید", 14f))
                return
            }
            val m = "%04d-%02d".format(Locale.US, parts[0].toInt(), parts[1].toInt())
            val income = db.total("income", m)
            val expense = db.total("expense", m)
            result.addView(text("مجموع واریزی: ${DB.fmt(income)} تومان", 18f, true).apply { fontFeatureSettings = "\"tnum\"" })
            result.addView(text("مجموع هزینه: ${DB.fmt(expense)} تومان", 18f, true).apply { fontFeatureSettings = "\"tnum\"" })
            result.addView(text("مانده ماه: ${DB.fmt(income - expense)} تومان", 20f, true, green).apply { fontFeatureSettings = "\"tnum\"" })
            result.addView(text("مانده کل ثبت‌شده: ${DB.fmt(db.total("income") - db.total("expense"))} تومان", 14f, false, muted).apply { fontFeatureSettings = "\"tnum\"" })
        }
        add(button("نمایش گزارش") { update() })
        update()
        add(button("بازگشت") { showHome() })
    }
}