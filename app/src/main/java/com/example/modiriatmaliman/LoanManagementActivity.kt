package com.example.modiriatmaliman

import android.app.AlertDialog
import android.os.Bundle
import android.database.sqlite.SQLiteDatabase
import android.view.Gravity
import android.view.View
import android.widget.*
import androidx.fragment.app.FragmentActivity
import java.util.Locale

private fun loanPersianDigits(value: String): String = value.map { ch ->
    if (ch in '0'..'9') ('۰'.code + (ch.code - '0'.code)).toChar() else ch
}.joinToString("")

private fun loanMoney(value: Long): String =
    loanPersianDigits(String.format(Locale.US, "%,d", value).replace(',', '.'))

internal data class LoanSummary(val remainingAmount: Long, val remainingInstallments: Int)
internal data class LoanItem(
    val id: Long, val lender: String, val principal: Long, val count: Int,
    val installmentAmount: Long, val firstDue: String, val note: String,
    val paidCount: Int, val remainingCount: Int, val remainingAmount: Long
)

internal object LoanStore {
    private fun open(context: android.content.Context): SQLiteDatabase {
        val file = context.getDatabasePath("finance.db")
        file.parentFile?.mkdirs()
        val db = SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READWRITE or SQLiteDatabase.CREATE_IF_NECESSARY)
        db.execSQL("CREATE TABLE IF NOT EXISTS loans(id INTEGER PRIMARY KEY AUTOINCREMENT,lender TEXT NOT NULL,principal INTEGER NOT NULL,installment_count INTEGER NOT NULL,installment_amount INTEGER NOT NULL,first_due TEXT NOT NULL,note TEXT)")
        db.execSQL("CREATE TABLE IF NOT EXISTS loan_installments(id INTEGER PRIMARY KEY AUTOINCREMENT,loan_id INTEGER NOT NULL,number INTEGER NOT NULL,amount INTEGER NOT NULL,due_day TEXT NOT NULL,paid INTEGER NOT NULL DEFAULT 0,paid_day TEXT,paid_bank TEXT,paid_card_last4 TEXT,FOREIGN KEY(loan_id) REFERENCES loans(id) ON DELETE CASCADE)")
        fun ensureColumn(name: String, declaration: String) { val c=db.rawQuery("PRAGMA table_info(loan_installments)", null); var found=false; while(c.moveToNext()) if(c.getString(1)==name) found=true; c.close(); if(!found) db.execSQL("ALTER TABLE loan_installments ADD COLUMN $name $declaration") }
        ensureColumn("paid_bank", "TEXT")
        ensureColumn("paid_card_last4", "TEXT")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_loan_installments ON loan_installments(loan_id,number)")
        return db
    }

    fun summary(context: android.content.Context): LoanSummary {
        val db = open(context)
        return try {
            val c = db.rawQuery("SELECT COALESCE(SUM(CASE WHEN paid=0 THEN amount ELSE 0 END),0),COALESCE(SUM(CASE WHEN paid=0 THEN 1 ELSE 0 END),0) FROM loan_installments", null)
            c.moveToFirst()
            LoanSummary(c.getLong(0), c.getInt(1)).also { c.close() }
        } finally { db.close() }
    }

    fun loans(context: android.content.Context): List<LoanItem> {
        val db = open(context)
        return try {
            val c = db.rawQuery(
                "SELECT l.id,l.lender,l.principal,l.installment_count,l.installment_amount,l.first_due,COALESCE(l.note,'')," +
                    "COALESCE(SUM(CASE WHEN i.paid=1 THEN 1 ELSE 0 END),0)," +
                    "COALESCE(SUM(CASE WHEN i.paid=0 THEN 1 ELSE 0 END),0)," +
                    "COALESCE(SUM(CASE WHEN i.paid=0 THEN i.amount ELSE 0 END),0) " +
                    "FROM loans l LEFT JOIN loan_installments i ON i.loan_id=l.id GROUP BY l.id ORDER BY l.id DESC", null)
            val result = mutableListOf<LoanItem>()
            while (c.moveToNext()) result.add(LoanItem(c.getLong(0),c.getString(1),c.getLong(2),c.getInt(3),c.getLong(4),c.getString(5),c.getString(6),c.getInt(7),c.getInt(8),c.getLong(9)))
            c.close()
            result
        } finally { db.close() }
    }

    fun create(context: android.content.Context, lender: String, principal: Long, count: Int, installment: Long, firstDue: String, note: String) {
        val db = open(context)
        db.beginTransaction()
        try {
            val values = android.content.ContentValues().apply {
                put("lender", lender); put("principal", principal); put("installment_count", count)
                put("installment_amount", installment); put("first_due", firstDue); put("note", note)
            }
            val id = db.insertOrThrow("loans", null, values)
            repeat(count) { index ->
                val due = addJalaliMonths(firstDue, index)
                val row = android.content.ContentValues().apply {
                    put("loan_id", id); put("number", index + 1); put("amount", installment); put("due_day", due)
                }
                db.insertOrThrow("loan_installments", null, row)
            }
            db.setTransactionSuccessful()
        } finally { db.endTransaction(); db.close() }
    }

    fun installments(context: android.content.Context, loanId: Long): List<Array<Any>> {
        val db = open(context)
        return try {
            val c = db.rawQuery("SELECT id,number,amount,due_day,paid,COALESCE(paid_day,''),COALESCE(paid_bank,''),COALESCE(paid_card_last4,'') FROM loan_installments WHERE loan_id=? ORDER BY number", arrayOf(loanId.toString()))
            val rows = mutableListOf<Array<Any>>()
            while(c.moveToNext()) rows.add(arrayOf(c.getLong(0),c.getInt(1),c.getLong(2),c.getString(3),c.getInt(4)==1,c.getString(5),c.getString(6),c.getString(7)))
            c.close()
            rows
        } finally { db.close() }
    }

    fun markPaid(context: android.content.Context, installmentId: Long, bank: String, cardLast4: String, paidDay: String) {
        val db = open(context)
        try {
            val values = android.content.ContentValues().apply {
                put("paid", 1)
                put("paid_day", paidDay)
                put("paid_bank", bank)
                put("paid_card_last4", cardLast4)
            }
            db.update("loan_installments", values, "id=?", arrayOf(installmentId.toString()))
        } finally { db.close() }
    }

    fun markUnpaid(context: android.content.Context, installmentId: Long) {
        val db = open(context)
        try {
            val values = android.content.ContentValues().apply {
                put("paid", 0); putNull("paid_day"); putNull("paid_bank"); putNull("paid_card_last4")
            }
            db.update("loan_installments", values, "id=?", arrayOf(installmentId.toString()))
        } finally { db.close() }
    }

    fun delete(context: android.content.Context, loanId: Long) {
        val db = open(context)
        db.beginTransaction()
        try {
            db.delete("loan_installments", "loan_id=?", arrayOf(loanId.toString()))
            db.delete("loans", "id=?", arrayOf(loanId.toString()))
            db.setTransactionSuccessful()
        } finally { db.endTransaction(); db.close() }
    }
}

private fun loanTodayJalali(): String {
    val c = java.util.Calendar.getInstance()
    val gy=c.get(java.util.Calendar.YEAR); val gm=c.get(java.util.Calendar.MONTH)+1; val gd=c.get(java.util.Calendar.DAY_OF_MONTH)
    val gDays=intArrayOf(0,31,59,90,120,151,181,212,243,273,304,334); val gy2=if(gm>2)gy+1 else gy
    var days=355666+365*gy+(gy2+3)/4-(gy2+99)/100+(gy2+399)/400+gd+gDays[gm-1]
    var jy=-1595+33*(days/12053); days%=12053; jy+=4*(days/1461); days%=1461
    if(days>365){jy+=(days-1)/365;days=(days-1)%365}
    val jm=if(days<186)1+days/31 else 7+(days-186)/30
    val jd=1+if(days<186)days%31 else (days-186)%30
    return "%04d-%02d-%02d".format(Locale.US,jy,jm,jd)
}

private fun addJalaliMonths(date: String, offset: Int): String {
    val p=date.split("-")
    val year=p.getOrNull(0)?.toIntOrNull() ?: 1405
    val month=p.getOrNull(1)?.toIntOrNull() ?: 1
    val day=p.getOrNull(2)?.toIntOrNull() ?: 1
    val total=year*12+(month-1)+offset
    val y=total/12; val m=total%12+1
    val max=when { m<=6->31; m<=11->30; Math.floorMod(y,33) in setOf(1,5,9,13,17,22,26,30)->30; else->29 }
    return "%04d-%02d-%02d".format(Locale.US,y,m,day.coerceAtMost(max))
}

class LoanManagementActivity : FragmentActivity() {
    private lateinit var root: LinearLayout
    private fun dp(v:Int)=(v*resources.displayMetrics.density).toInt()
    private val ink get()=FinancePalette.primary
    private val muted get()=FinancePalette.secondary

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        FinancePalette.configure(this)
        render()
    }

    private fun label(value:String,size:Float=14f,bold:Boolean=false,color:Int=ink)=TextView(this).apply {
        text=value; textSize=size; setTextColor(color); gravity=Gravity.RIGHT
        if(bold)setTypeface(null,android.graphics.Typeface.BOLD)
        setPadding(0,dp(4),0,dp(4))
    }

    private fun button(value:String,action:()->Unit)=Button(this).apply {
        text=value
        isAllCaps=false
        minHeight=dp(48)
        textSize=14f
        setTextColor(FinancePalette.onAccent)
        typeface=android.graphics.Typeface.create("sans-serif-medium",android.graphics.Typeface.NORMAL)
        background=android.graphics.drawable.GradientDrawable().apply {
            setColor(FinancePalette.accent)
            cornerRadius=dp(13).toFloat()
        }
        setPadding(dp(14),dp(8),dp(14),dp(8))
        elevation=dp(2).toFloat()
        setOnClickListener{action()}
    }

    private fun input(hintText:String)=EditText(this).apply {
        hint=hintText
        textSize=14f
        gravity=Gravity.RIGHT
        setSingleLine(true)
        setTextColor(FinancePalette.primary)
        setHintTextColor(FinancePalette.secondary)
        setPadding(dp(12),dp(11),dp(12),dp(11))
        background=android.graphics.drawable.GradientDrawable().apply {
            setColor(FinancePalette.surface)
            cornerRadius=dp(12).toFloat()
            setStroke(dp(1),FinancePalette.border)
        }
    }

    private fun render() {
        window.statusBarColor=FinancePalette.background
        window.navigationBarColor=FinancePalette.background
        window.decorView.systemUiVisibility=if(FinancePalette.isDark) 0 else View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        val scroll=ScrollView(this)
        root=LinearLayout(this).apply {
            orientation=LinearLayout.VERTICAL
            layoutDirection=View.LAYOUT_DIRECTION_RTL
            setPadding(dp(18),dp(18),dp(18),dp(22))
            setBackgroundColor(FinancePalette.background)
        }
        scroll.addView(root); setContentView(scroll)
        root.addView(label("مدیریت وام‌ها",25f,true))
        root.addView(label("ثبت وام، پیگیری اقساط و مشاهده مانده بازپرداخت",13f,false,muted))
        val summary=LoanStore.summary(this)
        val summaryCard=LinearLayout(this).apply {
            orientation=LinearLayout.VERTICAL
            setPadding(dp(18),dp(17),dp(18),dp(17))
            elevation=dp(2).toFloat()
            background=android.graphics.drawable.GradientDrawable().apply{
                setColor(FinancePalette.surface)
                cornerRadius=dp(20).toFloat()
                setStroke(dp(1),FinancePalette.border)
            }
        }
        summaryCard.addView(label("مانده کل وام‌ها",13f,false,muted))
        summaryCard.addView(label(loanMoney(summary.remainingAmount)+" تومان",25f,true,FinancePalette.danger))
        summaryCard.addView(label("تعداد اقساط باقی‌مانده: "+loanPersianDigits(summary.remainingInstallments.toString()),14f,true))
        root.addView(summaryCard,LinearLayout.LayoutParams(-1,-2).apply{bottomMargin=dp(12)})
        root.addView(button("＋ ثبت وام جدید"){newLoan()})
        root.addView(label("فهرست وام‌ها",18f,true).apply{setPadding(0,dp(18),0,dp(8))})
        val loans=LoanStore.loans(this)
        if(loans.isEmpty()) root.addView(label("هنوز وامی ثبت نشده است.",14f,false,muted))
        loans.forEach { loan ->
            val card=LinearLayout(this).apply {
                orientation=LinearLayout.VERTICAL
                setPadding(dp(17),dp(15),dp(17),dp(15))
                elevation=dp(2).toFloat()
                background=android.graphics.drawable.GradientDrawable().apply{
                    setColor(FinancePalette.surface)
                    cornerRadius=dp(19).toFloat()
                    setStroke(dp(1),FinancePalette.border)
                }
            }
            card.addView(label(loan.lender,17f,true))
            card.addView(label("مبلغ وام: "+loanMoney(loan.principal)+" تومان",13f,false,muted))
            card.addView(label("قسط: "+loanMoney(loan.installmentAmount)+" تومان  •  "+loanPersianDigits(loan.count.toString())+" قسط",13f,false,muted))
            card.addView(label("پرداخت‌شده: "+loanPersianDigits(loan.paidCount.toString())+"  |  باقی‌مانده: "+loanPersianDigits(loan.remainingCount.toString()),14f,true))
            card.addView(label("مانده بازپرداخت: "+loanMoney(loan.remainingAmount)+" تومان",16f,true,FinancePalette.danger))
            card.addView(button("مشاهده و ثبت پرداخت اقساط"){showInstallments(loan)})
            card.addView(button("حذف وام"){AlertDialog.Builder(this).setTitle("حذف وام").setMessage("این وام و سوابق اقساط آن حذف شود؟").setNegativeButton("انصراف",null).setPositiveButton("حذف"){_,_->LoanStore.delete(this,loan.id);render()}.show()})
            root.addView(card,LinearLayout.LayoutParams(-1,-2).apply{bottomMargin=dp(10)})
        }
        root.addView(button("بازگشت"){finish()})
    }

    private fun newLoan() {
        val lender=input("نام بانک یا ارائه‌دهنده وام")
        val principal=input("مبلغ وام دریافتی به تومان").apply{inputType=android.text.InputType.TYPE_CLASS_NUMBER;enableThousandsGrouping()}
        val count=input("تعداد کل اقساط").apply{inputType=android.text.InputType.TYPE_CLASS_NUMBER}
        val installment=input("مبلغ هر قسط به تومان").apply{inputType=android.text.InputType.TYPE_CLASS_NUMBER;enableThousandsGrouping()}
        val firstDue=input("تاریخ سررسید قسط اول (شمسی: ۱۴۰۵-۰۱-۱۵)").apply{setText(loanTodayJalali())}
        val note=input("توضیحات (اختیاری)")
        val box=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(dp(12),0,dp(12),0);addView(lender);addView(principal);addView(count);addView(installment);addView(firstDue);addView(note)}
        AlertDialog.Builder(this).setTitle("ثبت وام جدید").setView(box)
            .setNegativeButton("انصراف",null).setPositiveButton("ثبت وام"){_,_->
                fun number(e:EditText)=e.text.toString().replace(Regex("[^0-9۰-۹٠-٩]"),"").map{when(it){in '۰'..'۹'->(it.code-'۰'.code).toChar();in '٠'..'٩'->(it.code-'٠'.code).toChar();else->it}}.joinToString("").toLongOrNull()
                val amount=number(principal);val n=number(count);val each=number(installment)
                val due=firstDue.text.toString().trim().replace('/','-')
                val validDue=due.matches(Regex("\\d{4}-\\d{2}-\\d{2}"))
                if(lender.text.toString().isBlank()||amount==null||amount<=0||n==null||n !in 1L..600L||each==null||each<=0||!validDue) {
                    Toast.makeText(this,"اطلاعات وام یا تاریخ سررسید معتبر نیست",Toast.LENGTH_LONG).show()
                    return@setPositiveButton
                }
                LoanStore.create(this,lender.text.toString().trim(),amount,n.toInt(),each,due,note.text.toString().trim())
                Toast.makeText(this,"وام و برنامه اقساط ثبت شد",Toast.LENGTH_SHORT).show()
                render()
            }.show()
    }

    private fun showInstallments(loan:LoanItem) {
        val rows=LoanStore.installments(this,loan.id)
        val content=LinearLayout(this).apply {
            orientation=LinearLayout.VERTICAL
            setPadding(dp(16),dp(10),dp(16),dp(10))
            layoutDirection=View.LAYOUT_DIRECTION_RTL
            setBackgroundColor(FinancePalette.background)
        }
        rows.forEach { row ->
            val id=row[0] as Long
            val number=row[1] as Int
            val amount=row[2] as Long
            val due=row[3] as String
            val paid=row[4] as Boolean
            val paidDay=row[5] as String
            val bank=row[6] as String
            val cardLast4=row[7] as String
            val panel=LinearLayout(this).apply {
                orientation=LinearLayout.VERTICAL
                setPadding(dp(14),dp(12),dp(14),dp(12))
                background=android.graphics.drawable.GradientDrawable().apply {
                    setColor(FinancePalette.surface)
                    cornerRadius=dp(16).toFloat()
                    setStroke(dp(1),if(paid)FinancePalette.accent else FinancePalette.border)
                }
            }
            panel.addView(label("قسط "+loanPersianDigits(number.toString()),16f,true))
            panel.addView(label(loanMoney(amount)+" تومان",18f,true,FinancePalette.primary))
            panel.addView(label("سررسید: "+loanPersianDigits(due),12f,false,muted))
            if(paid) {
                panel.addView(label("وضعیت: پرداخت‌شده",13f,true,FinancePalette.accent))
                panel.addView(label("تاریخ پرداخت: "+loanPersianDigits(paidDay),12f,false,muted))
                panel.addView(label("پرداخت از کارت: "+bank+(if(cardLast4.isNotBlank())" • **** "+loanPersianDigits(cardLast4) else ""),12f,false,muted))
                panel.addView(button("لغو ثبت پرداخت"){ 
                    AlertDialog.Builder(this).setTitle("لغو پرداخت قسط")
                        .setMessage("وضعیت این قسط به پرداخت‌نشده برگردد؟")
                        .setNegativeButton("انصراف",null)
                        .setPositiveButton("تأیید"){_,_->LoanStore.markUnpaid(this,id);showInstallments(loan)}
                        .show()
                })
            } else {
                panel.addView(label("وضعیت: پرداخت‌نشده",13f,true,FinancePalette.danger))
                panel.addView(button("ثبت پرداخت قسط"){paymentDialog(loan,id,amount)})
            }
            content.addView(panel,LinearLayout.LayoutParams(-1,-2).apply{bottomMargin=dp(10)})
        }
        val scroll=ScrollView(this).apply { addView(content) }
        AlertDialog.Builder(this).setTitle("سوابق اقساط • "+loan.lender)
            .setView(scroll).setPositiveButton("بستن",null).show()
    }

    private fun paymentDialog(loan: LoanItem, installmentId: Long, amount: Long) {
        val bank=input("نام بانک یا کارت پرداخت‌کننده")
        val last4=input("چهار رقم آخر کارت (اختیاری)").apply {
            inputType=android.text.InputType.TYPE_CLASS_NUMBER
            filters=arrayOf(android.text.InputFilter.LengthFilter(4))
        }
        val paidDate=input("تاریخ واقعی پرداخت (شمسی: ۱۴۰۵-۰۹-۲۳)").apply {
            setText(loanTodayJalali())
        }
        val amountView=label("مبلغ قسط: "+loanMoney(amount)+" تومان",17f,true,FinancePalette.primary)
        val box=LinearLayout(this).apply {
            orientation=LinearLayout.VERTICAL
            layoutDirection=View.LAYOUT_DIRECTION_RTL
            setPadding(dp(18),dp(8),dp(18),dp(8))
            addView(amountView); addView(bank); addView(last4); addView(paidDate)
        }
        val dialog=AlertDialog.Builder(this).setTitle("ثبت جزئیات پرداخت")
            .setView(box).setNegativeButton("انصراف",null)
            .setPositiveButton("تأیید و ثبت پرداخت",null).create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val bankName=bank.text.toString().trim()
                val card=last4.text.toString().filter{it.isDigit()}
                val date=paidDate.text.toString().trim().replace('/','-')
                val validDate=date.matches(Regex("\\d{4}-\\d{2}-\\d{2}"))
                if(bankName.isBlank() || !validDate || (card.isNotBlank() && card.length!=4)) {
                    Toast.makeText(this,"نام بانک و تاریخ شمسی معتبر را وارد کنید؛ شماره کارت باید چهار رقم باشد",Toast.LENGTH_LONG).show()
                    return@setOnClickListener
                }
                LoanStore.markPaid(this,installmentId,bankName,card,date)
                dialog.dismiss()
                Toast.makeText(this,"پرداخت قسط ثبت شد",Toast.LENGTH_SHORT).show()
                render()
            }
        }
        dialog.show()
    }
}
