package com.example.modiriatmaliman

import android.app.Activity
import android.app.AlertDialog
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.*
import android.content.ContentValues
import android.content.Intent
import android.net.Uri
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.text.NumberFormat
import java.util.Locale

private fun paDigits(v:String)=v.replace(Regex("[۰-۹]")){(it.value[0].code-'۰'.code).toString()}.replace(Regex("[٠-٩]")){(it.value[0].code-'٠'.code).toString()}
private fun paMoney(v:Long)=NumberFormat.getInstance(Locale("fa","IR")).format(v)

class PersonAccountsActivity:Activity(){
 private lateinit var db:SQLiteDatabase
 private lateinit var root:LinearLayout
 private val green get()=FinancePalette.accent
 private val red get()=FinancePalette.danger
 private val success get()=FinancePalette.accent
 private val ink get()=FinancePalette.primary
 private val muted get()=FinancePalette.secondary
 private val bg get()=FinancePalette.background
 private val pageHistory=ArrayDeque<()->Unit>()
 private var currentPage:(()->Unit)?=null
 private var restoringPage=false
 private var swipeDownX=0f
 private var swipeDownY=0f
 private fun dp(v:Int)=(v*resources.displayMetrics.density).toInt()

 override fun onCreate(savedInstanceState:Bundle?){
  super.onCreate(savedInstanceState)
  FinancePalette.configure(this)
  window.statusBarColor=FinancePalette.background;window.navigationBarColor=FinancePalette.background
  window.decorView.systemUiVisibility=if(FinancePalette.isDark) 0 else View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
  // Use the exact same database helper as the main finance module.
  // This guarantees both modules read/write the same finance.db file.
  db=DB(this).writableDatabase
  db.execSQL("CREATE TABLE IF NOT EXISTS people(id INTEGER PRIMARY KEY AUTOINCREMENT,name TEXT NOT NULL UNIQUE,phone TEXT,note TEXT)")
  db.execSQL("CREATE TABLE IF NOT EXISTS person_transactions(id INTEGER PRIMARY KEY AUTOINCREMENT,person_id INTEGER NOT NULL,kind TEXT NOT NULL,amount INTEGER NOT NULL,day TEXT NOT NULL,note TEXT,statement_cycle INTEGER NOT NULL DEFAULT 1)")
  try{db.execSQL("ALTER TABLE person_transactions ADD COLUMN statement_cycle INTEGER NOT NULL DEFAULT 1")}catch(_:Exception){}
  db.execSQL("CREATE TABLE IF NOT EXISTS person_statement_state(person_id INTEGER PRIMARY KEY,current_cycle INTEGER NOT NULL DEFAULT 1)")
  val legacyPeople=db.rawQuery("SELECT id FROM people",null)
  while(legacyPeople.moveToNext()){
   val personId=legacyPeople.getLong(0)
   val exists=db.rawQuery("SELECT current_cycle FROM person_statement_state WHERE person_id=?",arrayOf(personId.toString()))
   val hasState=exists.moveToFirst();exists.close()
   if(!hasState){val initialCycle=if(bal(personId)==0L)2L else 1L;val state=ContentValues().apply{put("person_id",personId);put("current_cycle",initialCycle)};db.insert("person_statement_state",null,state)}
  }
  legacyPeople.close()
  db.execSQL("CREATE INDEX IF NOT EXISTS idx_person_tx ON person_transactions(person_id,day,id)")
  showList()
 }
 private fun registerPage(renderer:()->Unit){
  if(!restoringPage)currentPage?.let{pageHistory.addLast(it)}
  currentPage=renderer
  restoringPage=false
 }
 private fun navigateBack(){
  if(pageHistory.isNotEmpty()){
   val previous=pageHistory.removeLast()
   restoringPage=true
   previous()
  }else finish()
 }
 override fun onBackPressed(){navigateBack()}
 override fun dispatchTouchEvent(event:android.view.MotionEvent):Boolean{
  when(event.actionMasked){
   android.view.MotionEvent.ACTION_DOWN->{swipeDownX=event.x;swipeDownY=event.y}
   android.view.MotionEvent.ACTION_UP->{
    val dx=event.x-swipeDownX;val dy=event.y-swipeDownY
    if(dx>dp(90)&&dx>kotlin.math.abs(dy)*1.25f){navigateBack();return true}
   }
  }
  return super.dispatchTouchEvent(event)
 }
 private fun page(title:String,subtitle:String=""){
  root=LinearLayout(this).apply{orientation=1;layoutDirection=View.LAYOUT_DIRECTION_RTL;setPadding(dp(20),dp(18),dp(20),dp(20));setBackgroundColor(bg)}
  val sc=ScrollView(this);sc.isFillViewport=true;sc.addView(root);setContentView(sc)
  txt(title,25f,true,green)
  if(subtitle.isNotBlank())txt(subtitle,13f,false,muted)
 }
 private fun add(v:View){root.addView(v,LinearLayout.LayoutParams(-1,-2).apply{bottomMargin=dp(9)})}
 private fun txt(s:String,size:Float=15f,bold:Boolean=false,color:Int=ink){
  add(TextView(this).apply{text=s;textSize=size;setTextColor(color);gravity=Gravity.RIGHT;if(bold)setTypeface(null,1);setPadding(0,dp(5),0,dp(5))})
 }
 private fun btn(s:String,secondary:Boolean=false,f:()->Unit){
  add(Button(this).apply{
   text=s;isAllCaps=false;isEnabled=true;isClickable=true;minHeight=dp(50);minWidth=dp(44)
   textSize=14f;setPadding(dp(16),dp(8),dp(16),dp(8))
   setTextColor(if(secondary)FinancePalette.primary else FinancePalette.white)
   val shape=android.graphics.drawable.GradientDrawable().apply{
    setColor(if(secondary)FinancePalette.accentSoft else green)
    cornerRadius=dp(16).toFloat()
    setStroke(dp(1),if(secondary)FinancePalette.accentBorder else FinancePalette.gold)
   }
   background=android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(FinancePalette.rippleWhite),shape,null)
   setOnClickListener{f()}
  })
 }
 private fun inp(h:String,num:Boolean=false)=EditText(this).apply{hint=h;textSize=16f;gravity=Gravity.RIGHT;setSingleLine(true);if(num)inputType=android.text.InputType.TYPE_CLASS_NUMBER;setPadding(dp(12),dp(9),dp(12),dp(9));setTextColor(ink);setHintTextColor(muted);background=android.graphics.drawable.GradientDrawable().apply{setColor(FinancePalette.surface);cornerRadius=dp(13).toFloat();setStroke(dp(1),FinancePalette.border)}}
 private fun card(title:String,detail:String,action:()->Unit){
  val box=LinearLayout(this).apply{orientation=1;setPadding(dp(17),dp(14),dp(17),dp(14));background=android.graphics.drawable.GradientDrawable().apply{setColor(FinancePalette.surface);cornerRadius=dp(18).toFloat();setStroke(dp(1),FinancePalette.goldBorder)};isClickable=true;isFocusable=true;setOnClickListener{action()}}
  val detailColor=when{detail.contains("بدهکارم")||detail.contains("بدهی ما به اشخاص")->red;detail.contains("طلبکارم")||detail.contains("طلب ما از اشخاص")->success;else->green}
  val detailBg=when{detailColor==red->FinancePalette.dangerSoft;detailColor==success->FinancePalette.accentSoft;else->FinancePalette.white}
  val cardShape=android.graphics.drawable.GradientDrawable().apply{setColor(if(detailBg==FinancePalette.white)FinancePalette.white else detailBg);cornerRadius=dp(19).toFloat();setStroke(dp(1),if(detailColor==red)FinancePalette.dangerBorder else if(detailColor==success)FinancePalette.accentBorder else FinancePalette.border)}
  box.background=android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(FinancePalette.accentTint),cardShape,null)
  box.addView(TextView(this).apply{text=title;textSize=17f;setTextColor(ink);gravity=Gravity.RIGHT;setTypeface(null,1)})
  box.addView(TextView(this).apply{text=detail;textSize=14f;setTextColor(detailColor);gravity=Gravity.RIGHT;setTypeface(null,1);fontFeatureSettings="\"tnum\""})
  add(box)
 }
 private fun bal(id:Long):Long{
  val c=db.rawQuery("SELECT COALESCE(SUM(CASE WHEN kind='received' THEN amount ELSE -amount END),0) FROM person_transactions WHERE person_id=?",arrayOf(id.toString()))
  c.moveToFirst();val n=c.getLong(0);c.close();return n
 }
 private fun ensureStatementState(personId:Long){
  val c=db.rawQuery("SELECT current_cycle FROM person_statement_state WHERE person_id=?",arrayOf(personId.toString()))
  val exists=c.moveToFirst();c.close()
  if(!exists){val initial=if(bal(personId)==0L)2L else 1L;val v=ContentValues().apply{put("person_id",personId);put("current_cycle",initial)};db.insert("person_statement_state",null,v)}
 }
 private fun currentStatementCycle(personId:Long):Long{
  ensureStatementState(personId)
  val c=db.rawQuery("SELECT current_cycle FROM person_statement_state WHERE person_id=?",arrayOf(personId.toString()))
  c.moveToFirst();val cycle=c.getLong(0);c.close();return cycle
 }
 private fun setStatementCycle(personId:Long,cycle:Long){
  val v=ContentValues().apply{put("current_cycle",cycle)}
  db.update("person_statement_state",v,"person_id=?",arrayOf(personId.toString()))
 }
 private fun statementCycleBalance(personId:Long,cycle:Long):Long{
  val c=db.rawQuery("SELECT COALESCE(SUM(CASE WHEN kind='received' THEN amount ELSE -amount END),0) FROM person_transactions WHERE person_id=? AND statement_cycle=?",arrayOf(personId.toString(),cycle.toString()))
  c.moveToFirst();val value=c.getLong(0);c.close();return value
 }
 private fun status(b:Long)=when{b>0L->"بدهکارم";b<0L->"طلبکارم";else->"تسویه"}
 private fun showList(){
  if(!restoringPage){
   pageHistory.clear()
   currentPage=null
  }
  registerPage{showList()}
  page("حساب اشخاص","دفتر معین اشخاص • ثبت دریافت، پرداخت و مانده حساب")
  val c=db.rawQuery("SELECT COUNT(*) FROM people",null);c.moveToFirst();val count=c.getInt(0);c.close()
  var totalPositive=0L;var totalNegative=0L
  val totals=db.rawQuery("SELECT COALESCE(SUM(CASE WHEN x.balance>0 THEN x.balance ELSE 0 END),0),COALESCE(SUM(CASE WHEN x.balance<0 THEN -x.balance ELSE 0 END),0) FROM (SELECT p.id,COALESCE(SUM(CASE WHEN t.kind='received' THEN t.amount ELSE -t.amount END),0) balance FROM people p LEFT JOIN person_transactions t ON t.person_id=p.id GROUP BY p.id) x",null)
  if(totals.moveToFirst()){totalPositive=totals.getLong(0);totalNegative=totals.getLong(1)};totals.close()
  card("اشخاص ثبت‌شده",count.toString()+" شخص • بدهی ما به اشخاص: "+paMoney(totalPositive)+" تومان • طلب ما از اشخاص: "+paMoney(totalNegative)+" تومان"){}
  btn("＋ افزودن شخص جدید"){addPerson()}
  btn("گزارش جامع اشخاص"){summary()}
  txt("فهرست اشخاص",18f,true)
  val q=inp("جست‌وجوی نام شخص")
  add(q)
  val list=LinearLayout(this).apply{orientation=1}
  add(list)
  fun render(filter:String){
   list.removeAllViews()
   val cur=db.rawQuery("SELECT id,name,phone FROM people WHERE name LIKE ? ORDER BY name",arrayOf("%$filter%"))
   if(!cur.moveToFirst())list.addView(TextView(this).apply{text=if(filter.isBlank())"هنوز شخصی ثبت نشده است." else "موردی پیدا نشد.";textSize=14f;setTextColor(muted);gravity=Gravity.RIGHT})
   else do{val id=cur.getLong(0);val name=cur.getString(1);val phone=cur.getString(2).orEmpty();val b=bal(id)
    val box=LinearLayout(this).apply{orientation=1;setPadding(dp(14),dp(12),dp(14),dp(12));background=android.graphics.drawable.GradientDrawable().apply{setColor(FinancePalette.surface);cornerRadius=dp(13).toFloat();setStroke(dp(1),FinancePalette.border)}}
    box.addView(TextView(this).apply{text=name;textSize=18f;setTextColor(ink);gravity=Gravity.RIGHT;setTypeface(null,1);setOnClickListener{showPerson(id)}})
    box.addView(TextView(this).apply{text=status(b)+" • "+paMoney(kotlin.math.abs(b))+" تومان"+if(phone.isNotBlank())" • "+phone else "";textSize=13f;setTextColor(if(b>0L)red else if(b<0L)success else muted);gravity=Gravity.RIGHT;setOnClickListener{showPerson(id)}})
    val actions=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;layoutDirection=View.LAYOUT_DIRECTION_RTL}
    val receive=Button(this).apply{text="＋ دریافت";isAllCaps=false;textSize=12f;minHeight=dp(44);setTextColor(FinancePalette.onAccent);background=android.graphics.drawable.GradientDrawable().apply{setColor(green);cornerRadius=dp(13).toFloat()};setOnClickListener{showPerson(id,"received")}}
    val pay=Button(this).apply{text="− پرداخت";isAllCaps=false;textSize=12f;minHeight=dp(44);setTextColor(green);background=android.graphics.drawable.GradientDrawable().apply{setColor(FinancePalette.accentSoft);cornerRadius=dp(13).toFloat();setStroke(dp(1),FinancePalette.accentBorder)};setOnClickListener{showPerson(id,"paid")}}
    actions.addView(receive,LinearLayout.LayoutParams(0,dp(44),1f).apply{marginEnd=dp(5)})
    actions.addView(pay,LinearLayout.LayoutParams(0,dp(44),1f).apply{marginStart=dp(5)})
    box.addView(actions)
    box.setOnClickListener{showPerson(id)}
    list.addView(box,LinearLayout.LayoutParams(FinancePalette.white,-2).apply{bottomMargin=dp(8)})
   }while(cur.moveToNext())
   cur.close()
  }
  render("")
  q.addTextChangedListener(object:android.text.TextWatcher{override fun beforeTextChanged(s:CharSequence?,start:Int,count:Int,after:Int){};override fun onTextChanged(s:CharSequence?,start:Int,before:Int,count:Int){render(s?.toString().orEmpty())};override fun afterTextChanged(s:android.text.Editable?){}})
  btn("بازگشت به صفحه اصلی", secondary=true) { finish() }
 }
 private fun addPerson(){
  val n=inp("نام و نام خانوادگی");val ph=inp("شماره تماس (اختیاری)",true);val note=inp("توضیحات")
  val box=LinearLayout(this).apply{orientation=1;addView(n);addView(ph);addView(note)}
  AlertDialog.Builder(this).setTitle("افزودن شخص").setView(box).setPositiveButton("ذخیره"){_,_->
   val name=n.text.toString().trim()
   if(name.isEmpty())toast("نام شخص را وارد کنید") else try{
    val v=ContentValues().apply{put("name",name);put("phone",ph.text.toString());put("note",note.text.toString())}
    db.insertOrThrow("people",null,v);showList()
   }catch(e:Exception){toast("این نام قبلاً ثبت شده یا اطلاعات نامعتبر است")}
  }.setNegativeButton("انصراف",null).show()
 }
 private fun showPerson(id:Long,initialKind:String?=null){
  registerPage{showPerson(id)}
  val p=db.rawQuery("SELECT name,phone,note FROM people WHERE id=?",arrayOf(id.toString()))
  if(!p.moveToFirst()){p.close();showList();return}
  val name=p.getString(0);val phone=p.getString(1).orEmpty();val note=p.getString(2).orEmpty();p.close()
  val b=bal(id)
  page(name,"کارت حساب شخص • ثبت و اصلاح عملیات در همین صفحه")
  val balanceText=when{
   b>0L->"بدهکارم"
   b<0L->"طلبکارم"
   else->"حساب تسویه است"
  }
  card("مانده حساب",paMoney(kotlin.math.abs(b))+" تومان • "+balanceText){}
  txt("راهنمای مانده: دریافت پول از شخص = بدهی ما؛ پرداخت پول به شخص = طلب ما.",12f,false,muted)
  if(phone.isNotBlank())txt("شماره تماس: "+phone,13f,false,muted)
  if(note.isNotBlank())txt("توضیحات: "+note,13f,false,muted)
  txt("ثبت سریع عملیات",18f,true)
  val amount=inp("مبلغ به تومان",true).apply{enableThousandsGrouping()}
  val date=inp("تاریخ شمسی (سال-ماه-روز)").apply{setText(today())}
  val memo=inp("شرح عملیات (اختیاری)")
  val type=Spinner(this).apply{
   adapter=ArrayAdapter(this@PersonAccountsActivity,android.R.layout.simple_spinner_dropdown_item,arrayOf("دریافت از شخص • بدهکارم","پرداخت به شخص • طلبکارم"))
   if(initialKind=="paid")setSelection(1)
  }
  add(type)
  txt("مبلغ",12f,false,muted);add(amount)
  txt("تاریخ شمسی",12f,false,muted);add(date)
  txt("شرح",12f,false,muted);add(memo)
  btn("＋ ثبت عملیات در همین صفحه"){
   val value=paDigits(amount.text.toString()).replace(Regex("[^0-9]"),"").trim().toLongOrNull()
   val rawDay=paDigits(date.text.toString()).trim().replace('/','-')
   val parts=rawDay.split("-")
   val validDate=parts.size==3 && parts.all{it.toIntOrNull()!=null} && run{
    val y=parts[0].toInt();val m=parts[1].toInt();val d=parts[2].toInt()
    val max=when{m in 1..6->31;m in 7..11->30;m==12 && Math.floorMod(y,33) in setOf(1,5,9,13,17,22,26,30)->30;m==12->29;else->0}
    y in 1200..1600 && d in 1..max
   }
   if(value==null||value<=0||!validDate){toast("مبلغ مثبت و تاریخ شمسی معتبر وارد کنید")}
   else{
    val normalized="%04d-%02d-%02d".format(Locale.US,parts[0].toInt(),parts[1].toInt(),parts[2].toInt())
    val kind=if(type.selectedItemPosition==0)"received" else "paid"
    ensureStatementState(id)
    var cycle=currentStatementCycle(id)
    if(statementCycleBalance(id,cycle)==0L){cycle+=1L;setStatementCycle(id,cycle)}
    val v=ContentValues().apply{put("person_id",id);put("kind",kind);put("amount",value);put("day",normalized);put("note",memo.text.toString().trim());put("statement_cycle",cycle)}
    if(db.insert("person_transactions",null,v)==-1L)toast("ثبت عملیات انجام نشد")
    else{toast("عملیات ثبت شد");askToSendSmsReport(id,name,kind,value,normalized,memo.text.toString().trim(),cycle,statementCycleBalance(id,cycle));showPerson(id)}
   }
  }
  val tools=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;layoutDirection=View.LAYOUT_DIRECTION_RTL}
  val editPersonButton=Button(this).apply{text="ویرایش مشخصات";isAllCaps=false;setOnClickListener{editPerson(id,name,phone,note)}}
  val reportButton=Button(this).apply{text="گزارش حساب";isAllCaps=false;setOnClickListener{personReport(id,name)}}
  tools.addView(editPersonButton,LinearLayout.LayoutParams(0,dp(46),1f).apply{marginEnd=dp(4)})
  tools.addView(reportButton,LinearLayout.LayoutParams(0,dp(46),1f).apply{marginStart=dp(4)})
  add(tools)
  txt("گردش حساب و اصلاح عملیات",18f,true)
  val c=db.rawQuery("SELECT id,kind,amount,day,note FROM person_transactions WHERE person_id=? ORDER BY day DESC,id DESC LIMIT 50",arrayOf(id.toString()))
  if(!c.moveToFirst())txt("هنوز دریافتی یا پرداختی ثبت نشده است.",13f,false,muted)
  else do{
   val txId=c.getLong(0);val kind=c.getString(1);val amountValue=c.getLong(2);val dayValue=c.getString(3);val detail=c.getString(4).orEmpty()
   val panel=LinearLayout(this).apply{orientation=1;setPadding(dp(13),dp(10),dp(13),dp(10));background=android.graphics.drawable.GradientDrawable().apply{setColor(FinancePalette.surface);cornerRadius=dp(13).toFloat();setStroke(dp(1),FinancePalette.border)}}
   panel.addView(TextView(this).apply{text=(if(kind=="received")"دریافت از شخص • بدهی ما" else "پرداخت به شخص • طلب ما")+"  |  "+paMoney(amountValue)+" تومان";textSize=15f;setTextColor(ink);gravity=Gravity.RIGHT;setTypeface(null,1)})
   panel.addView(TextView(this).apply{text=dayValue+(if(detail.isNotBlank())" • "+detail else "");textSize=12f;setTextColor(muted);gravity=Gravity.RIGHT})
   val actions=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;layoutDirection=View.LAYOUT_DIRECTION_RTL}
   val edit=Button(this).apply{text="✎ اصلاح";isAllCaps=false;setOnClickListener{editTransaction(txId,id,name)}}
   val delete=Button(this).apply{text="حذف";isAllCaps=false;setTextColor(FinancePalette.danger);setOnClickListener{
    AlertDialog.Builder(this@PersonAccountsActivity).setTitle("حذف عملیات")
     .setMessage("این تراکنش حذف شود؟ مانده حساب بلافاصله دوباره محاسبه می‌شود.")
     .setNegativeButton("انصراف",null).setPositiveButton("حذف"){_,_->
      if(db.delete("person_transactions","id=? AND person_id=?",arrayOf(txId.toString(),id.toString()))>0){toast("تراکنش حذف شد");showPerson(id)}
     }.show()
   }}
   actions.addView(edit,LinearLayout.LayoutParams(0,dp(42),1f).apply{marginEnd=dp(4)})
   actions.addView(delete,LinearLayout.LayoutParams(0,dp(42),1f).apply{marginStart=dp(4)})
   panel.addView(actions)
   add(panel)
  }while(c.moveToNext())
  c.close()
  btn("بازگشت به فهرست اشخاص",secondary=true){showList()}
 }
 private fun askToSendSmsReport(id:Long,name:String,kind:String,amount:Long,day:String,note:String,cycle:Long,balance:Long){
   val c=db.rawQuery("SELECT phone FROM people WHERE id=?",arrayOf(id.toString()))
   val phone=if(c.moveToFirst())c.getString(0).orEmpty().trim() else ""
   c.close()
   if(phone.isBlank()){
    if(balance==0L)setStatementCycle(id,cycle+1L)
    AlertDialog.Builder(this).setTitle("شماره تماس ثبت نشده")
     .setMessage("تراکنش ذخیره شد، اما برای ارسال صورت‌حساب باید شماره موبایل این شخص را در مشخصات او ثبت کنید.")
     .setPositiveButton("ویرایش مشخصات"){_,_->editPersonForSms(id)}
     .setNegativeButton("فعلاً نه",null).show()
    return
   }
   val rows=db.rawQuery("SELECT kind,amount,day,note FROM person_transactions WHERE person_id=? AND statement_cycle=? ORDER BY day,id",arrayOf(id.toString(),cycle.toString()))
   var received=0L;var paid=0L
   val details=StringBuilder()
   while(rows.moveToNext()){
    val rowKind=rows.getString(0);val rowAmount=rows.getLong(1);val rowDay=rows.getString(2);val rowNote=rows.getString(3).orEmpty()
    if(rowKind=="received")received+=rowAmount else paid+=rowAmount
    details.append("\n").append(rowDay).append(" • ").append(if(rowKind=="received")"دریافت از شما: " else "پرداخت به شما: ").append(paMoney(rowAmount)).append(" تومان")
    if(rowNote.isNotBlank())details.append(" (").append(rowNote).append(")")
   }
   rows.close()
   val message=buildString{
    append("صورت‌حساب دوره جاری: ").append(name)
    append("\nریز تمام تراکنش‌ها:").append(details)
    append("\nجمع دریافت‌ها: ").append(paMoney(received)).append(" تومان")
    append("\nجمع پرداخت‌ها: ").append(paMoney(paid)).append(" تومان")
    append("\nمانده: ").append(paMoney(kotlin.math.abs(balance))).append(" تومان")
    append(if(balance==0L)"\nوضعیت: تسویه کامل" else "\nوضعیت: "+status(balance))
   }
   if(balance==0L)setStatementCycle(id,cycle+1L)
   AlertDialog.Builder(this).setTitle("ارسال صورت‌حساب پیامکی؟")
    .setMessage("صورت‌حساب شامل تمام تراکنش‌های این دوره ("+paMoney(received)+" دریافت و "+paMoney(paid)+" پرداخت) است.")
    .setPositiveButton("باز کردن پیامک"){_,_->
     try{val sms=Intent(Intent.ACTION_SENDTO,Uri.parse("smsto:"+Uri.encode(phone)));sms.putExtra("sms_body",message);startActivity(sms)}
     catch(e:Exception){toast("برنامه پیامک در دسترس نیست")}
    }.setNegativeButton("بعداً",null).show()
  }
private fun editPersonForSms(id:Long){
  val p=db.rawQuery("SELECT name,phone,note FROM people WHERE id=?",arrayOf(id.toString()))
  if(!p.moveToFirst()){p.close();return}
  val name=p.getString(0);val phone=p.getString(1).orEmpty();val note=p.getString(2).orEmpty();p.close()
  editPerson(id,name,phone,note)
 }
 private fun editPerson(id:Long,name:String,phone:String,note:String){
  val n=inp("نام شخص").apply{setText(name)};val ph=inp("شماره تماس").apply{setText(phone)};val memo=inp("توضیحات").apply{setText(note)}
  val box=LinearLayout(this).apply{orientation=1;addView(n);addView(ph);addView(memo)}
  AlertDialog.Builder(this).setTitle("ویرایش مشخصات").setView(box).setPositiveButton("ذخیره"){_,_->
   val v=ContentValues().apply{put("name",n.text.toString().trim());put("phone",ph.text.toString());put("note",memo.text.toString())}
   if(v.getAsString("name").isNullOrBlank())toast("نام نمی‌تواند خالی باشد") else try{db.update("people",v,"id=?",arrayOf(id.toString()));showPerson(id)}catch(e:Exception){toast("نام تکراری است")}
  }.setNegativeButton("انصراف",null).show()
 }
 private fun transactionActions(transactionId:Long,personId:Long,personName:String){
  AlertDialog.Builder(this)
   .setTitle("مدیریت تراکنش")
   .setItems(arrayOf("ویرایش دریافت / پرداخت","حذف تراکنش","انصراف")){dialog,which->
    when(which){
     0->editTransaction(transactionId,personId,personName)
     1->AlertDialog.Builder(this)
       .setTitle("حذف تراکنش")
       .setMessage("این عملیات قابل بازگشت نیست. آیا از حذف این تراکنش مطمئن هستید؟ مانده حساب پس از حذف دوباره محاسبه می‌شود.")
       .setPositiveButton("حذف"){_,_->
        val deleted=db.delete("person_transactions","id=? AND person_id=?",arrayOf(transactionId.toString(),personId.toString()))
        if(deleted>0){toast("تراکنش حذف شد و مانده حساب به‌روزرسانی شد");showPerson(personId)}
        else toast("تراکنش پیدا نشد")
       }
       .setNegativeButton("انصراف",null).show()
    }
   }.show()
 }
 private fun editTransaction(transactionId:Long,personId:Long,personName:String){
  val c=db.rawQuery("SELECT kind,amount,day,note FROM person_transactions WHERE id=? AND person_id=?",arrayOf(transactionId.toString(),personId.toString()))
  if(!c.moveToFirst()){c.close();toast("تراکنش پیدا نشد");showPerson(personId);return}
  val kind=c.getString(0);val oldAmount=c.getLong(1);val oldDay=c.getString(2);val oldNote=c.getString(3).orEmpty();c.close()
  val type=Spinner(this).apply{
   adapter=ArrayAdapter(this@PersonAccountsActivity,android.R.layout.simple_spinner_dropdown_item,arrayOf("دریافت از شخص • بدهی ما","پرداخت به شخص • طلب ما"))
   setSelection(if(kind=="received")0 else 1)
  }
  val amount=inp("مبلغ به تومان",true).apply{setText(paMoney(oldAmount));enableThousandsGrouping()}
  val date=inp("تاریخ شمسی (سال-ماه-روز)").apply{setText(oldDay)}
  val note=inp("شرح عملیات").apply{setText(oldNote)}
  val box=LinearLayout(this).apply{orientation=1;addView(type);addView(amount);addView(date);addView(note)}
  AlertDialog.Builder(this).setTitle("اصلاح عملیات").setView(box)
   .setPositiveButton("ذخیره اصلاحات"){_,_->
    val value=paDigits(amount.text.toString()).replace(Regex("[^0-9]"),"").toLongOrNull()
    val rawDay=paDigits(date.text.toString()).trim().replace('/','-')
    val parts=rawDay.split("-")
    val validDate=parts.size==3 && parts.all{it.toIntOrNull()!=null} && run{
     val y=parts[0].toInt();val m=parts[1].toInt();val d=parts[2].toInt()
     val max=when{m in 1..6->31;m in 7..11->30;m==12 && Math.floorMod(y,33) in setOf(1,5,9,13,17,22,26,30)->30;m==12->29;else->0}
     y in 1200..1600 && d in 1..max
    }
    if(value==null||value<=0||!validDate){toast("مبلغ مثبت و تاریخ شمسی معتبر وارد کنید");return@setPositiveButton}
    val normalized="%04d-%02d-%02d".format(Locale.US,parts[0].toInt(),parts[1].toInt(),parts[2].toInt())
    val values=ContentValues().apply{put("kind",if(type.selectedItemPosition==0)"received" else "paid");put("amount",value);put("day",normalized);put("note",note.text.toString().trim())}
    val updated=db.update("person_transactions",values,"id=? AND person_id=?",arrayOf(transactionId.toString(),personId.toString()))
    if(updated>0){toast("نوع، مبلغ و جزئیات تراکنش اصلاح شد؛ مانده به‌روز شد");showPerson(personId)}else toast("ذخیره تغییرات انجام نشد")
   }.setNegativeButton("انصراف",null).show()
 }
 private fun summary(){
  page("گزارش جامع اشخاص","خلاصه مانده‌ها و گردش کلی حساب‌ها")
  var received=0L;var paid=0L
  val totals=db.rawQuery("SELECT COALESCE(SUM(CASE WHEN kind='received' THEN amount ELSE 0 END),0),COALESCE(SUM(CASE WHEN kind='paid' THEN amount ELSE 0 END),0) FROM person_transactions",null)
  if(totals.moveToFirst()){received=totals.getLong(0);paid=totals.getLong(1)};totals.close()
  val people=db.rawQuery("SELECT id,name FROM people ORDER BY name",null)
  var credit=0L;var debt=0L;var settled=0
  while(people.moveToNext()){val id=people.getLong(0);val name=people.getString(1);val b=bal(id);if(b>0)credit+=b else if(b<0)debt-=b else settled++;card(name,status(b)+" • "+paMoney(kotlin.math.abs(b))+" تومان"){showPerson(id)}}
  people.close()
  card("جمع دریافتی‌ها",paMoney(received)+" تومان"){}
  card("جمع پرداختی‌ها",paMoney(paid)+" تومان"){}
  card("مانده خالص",paMoney(received-paid)+" تومان"){}
  card("بدهی ما به اشخاص",paMoney(credit)+" تومان"){}
  card("طلب ما از اشخاص",paMoney(debt)+" تومان"){}
  txt("تعداد حساب‌های تسویه‌شده: "+settled,14f,false,muted)
  btn("بازگشت به فهرست", secondary=true) { showList() }
 }
 private fun personReport(id:Long,name:String){
  registerPage{personReport(id,name)}
  page("گزارش حساب • "+name,"ریزگردش، جمع عملیات و مانده نهایی")
  var received=0L;var paid=0L
  val sums=db.rawQuery("SELECT kind,COALESCE(SUM(amount),0),COUNT(*) FROM person_transactions WHERE person_id=? GROUP BY kind",arrayOf(id.toString()))
  var count=0
  while(sums.moveToNext()){if(sums.getString(0)=="received")received=sums.getLong(1) else paid=sums.getLong(1);count+=sums.getInt(2)}
  sums.close();val b=received-paid
  card("مجموع دریافتی",paMoney(received)+" تومان"){}
  card("مجموع پرداختی",paMoney(paid)+" تومان"){}
  card("مانده نهایی",paMoney(kotlin.math.abs(b))+" تومان • "+(if(b>0)"بدهکارم" else if(b<0)"طلبکارم" else "تسویه")){}
  txt("تعداد عملیات: "+count,14f,false,muted);txt("ریزگردش حساب",18f,true)
  val c=db.rawQuery("SELECT id,kind,amount,day,note FROM person_transactions WHERE person_id=? ORDER BY day DESC,id DESC",arrayOf(id.toString()))
  if(!c.moveToFirst())txt("تراکنشی برای نمایش وجود ندارد.",13f,false,muted)
  else do{val txId=c.getLong(0);val k=c.getString(1);val a=c.getLong(2);val d=c.getString(3);val memo=c.getString(4).orEmpty();card((if(k=="received")"دریافتی" else "پرداختی")+" • "+paMoney(a)+" تومان",d+(if(memo.isNotBlank())" • "+memo else "")+" • برای ویرایش یا حذف لمس کنید"){transactionActions(txId,id,name)} }while(c.moveToNext())
  c.close()
  btn("بازگشت به حساب شخص", secondary=true) { showPerson(id) }
 }
 private fun today():String{
  val c=java.util.Calendar.getInstance();val gy=c.get(1);val gm=c.get(2)+1;val gd=c.get(5);val gdays=intArrayOf(0,31,59,90,120,151,181,212,243,273,304,334);val gy2=if(gm>2)gy+1 else gy
  var days=355666+365*gy+(gy2+3)/4-(gy2+99)/100+(gy2+399)/400+gd+gdays[gm-1];var jy=-1595+33*(days/12053);days%=12053;jy+=4*(days/1461);days%=1461
  if(days>365){jy+=(days-1)/365;days=(days-1)%365};val jm=if(days<186)1+days/31 else 7+(days-186)/30;val jd=1+if(days<186)days%31 else (days-186)%30
  return "%04d-%02d-%02d".format(Locale.US,jy,jm,jd)
 }
 private fun toast(s:String){Toast.makeText(this,s,Toast.LENGTH_LONG).show()}
}
