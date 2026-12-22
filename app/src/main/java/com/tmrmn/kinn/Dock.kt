package com.tmrmn.kinn

import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.ColorStateList
import android.graphics.*
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.RippleDrawable
import android.text.TextUtils
import android.view.*
import android.widget.FrameLayout
import android.widget.ImageView
import androidx.core.graphics.ColorUtils
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButton
import com.google.android.material.R as M
import com.google.android.material.color.DynamicColors
import com.google.android.material.color.MaterialColors
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt

// The Dock: a row of pinned apps below Kinn's buttons, which rise with it, or above them (pref "dockAbove"), opened by
// the gestures set to it (with taps handled by Kinn only); sizes in dp.
object Dock {
    const val most=6     // apps it holds
    const val size=76    // the row's thickness around its icons
    const val pad=8      // and more on its edge side: between the icons and the screen's edge (below) or the bar (above)
    const val icon=52    // the visible circle: Pixel's dock icon (57 dp box, its art ~92 % of it), the same at every density
    const val slot=64    // an app's extent along the row
    const val gap=8      // between the bar and Remove, shown while an app is dragged
    const val recent=5   // recent apps shown, the one in front aside
    const val days=7     // how far back recent apps are looked for
    const val lift=1.1f  // a held app's scale
    // A legacy (non-adaptive) icon's size in its white circle: Launcher3's for a full square (LEGACY_ICON_SCALE .7 × √(375/576)).
    const val legacy=.565f
}
// Like Pixel's dock: Dock.icon, but no wider than a slot leaves room for on a narrow screen.
fun Context.dockIcon() = min(dp(Dock.icon),resources.displayMetrics.widthPixels.coerceAtMost(resources.displayMetrics.heightPixels)/Dock.most-dp(12))
// The pinned apps in order: package names joined by commas (pref "dockApps"). Ones uninstalled since (no launcher entry)
// are left out, so they don't hold a slot, and the next save drops them; installed=false skips that check for Kinn's bar,
// which reads this on every touch and leaves them out of its row anyway (DockRow).
fun Context.dockApps(installed:Boolean=true) = prefs.getString("dockApps","")!!.split(',').filter { it.isNotEmpty() && (!installed || entry(it)!=null) }
// The Dock shows the recent apps (pref "dockSource" 1) instead of the pinned ones (0).
fun Context.recentDock() = prefs.getInt("dockSource",0)==1
fun Context.saveDock(list:List<String>) = prefs.edit().putString("dockApps",list.joinToString(",")).apply()
// An app's launcher entry, or null once it has none (uninstalled, disabled).
fun Context.entry(pkg:String) = packageManager.getLaunchIntentForPackage(pkg)?.let { packageManager.resolveActivity(it,0)?.activityInfo }
// An app's launcher icon in a circle, size px across. An adaptive icon's layers reach a quarter past its bounds, so they fill it;
// a legacy one sits scaled down on a white circle, as on Pixel's launcher.
// shortcut: no IconNormalizer, so a legacy icon with its own transparent margin draws smaller than there; measure its opaque bounds if that shows.
fun Context.roundIcon(info:ActivityInfo,size:Int):Bitmap = Bitmap.createBitmap(size,size,Bitmap.Config.ARGB_8888).also { b ->
    val icon=info.loadIcon(packageManager).apply { setBounds(0,0,size,size) }
    val canvas=Canvas(b)
    if(icon !is AdaptiveIconDrawable) {
        canvas.drawCircle(size/2f,size/2f,size/2f,Paint(Paint.ANTI_ALIAS_FLAG).apply { color=Color.WHITE })
        val inset=(size*(1-Dock.legacy)/2).roundToInt()
        icon.setBounds(inset,inset,size-inset,size-inset)
        return@also icon.draw(canvas)
    }
    canvas.clipPath(Path().apply { addCircle(size/2f,size/2f,size/2f,Path.Direction.CW) })
    icon.background?.draw(canvas)
    icon.foreground?.draw(canvas)
}

// The Dock's row: its apps evenly spaced (a column on a side bar), each its round icon, its ripple in the button colour
// (ink). Apps without a launcher entry are left out. Pinned apps are edited in place like Pixel's dock: a long press lifts an
// app and drags it (ItemTouchHelper) to a new place, the others making room, or onto remove above Kinn's bar, which is edge
// px thick there (0 above the row); keep saves their new list. Recent apps are filled in as it opens (fill()), or ask shows
// without Usage access. close closes the Dock.
class DockRow(c:Context, private val side:Int, apps:List<String>, private val recent:Boolean, private val ink:Int, private val edge:Int,
    private val close:()->Unit, private val keep:(List<String>)->Unit): FrameLayout(c) {
    // Remove, the drop target above Kinn's bar while an app is dragged (pinned apps only).
    val remove = if(recent) null else MaterialButton(c.material()).apply {
        setText(R.string.remove_item); setIconResource(R.drawable.ic_close); isClickable=false; isFocusable=false; visibility=View.INVISIBLE }
    private val vertical=side!=Gravity.BOTTOM
    // Instead of the recent apps while Usage access is off: opens its permission page. A side bar has room for its icon only.
    private val ask = if(!recent) null else MaterialButton(c.material()).apply {
        val label=c.getString(R.string.usage_needs)
        if(vertical) { contentDescription=label; iconPadding=0 } else text=label
        maxLines=1
        ellipsize=TextUtils.TruncateAt.END
        setIconResource(R.drawable.ic_open_in_new)
        // Centred: Material pins an icon to the start, with less padding there, for a label after it.
        if(vertical) { iconGravity=MaterialButton.ICON_GRAVITY_TEXT_START; setPaddingRelative(paddingEnd,paddingTop,paddingEnd,paddingBottom) }
        visibility=View.GONE
        setOnClickListener { close(); c.startActivity(kinn().putExtra("usage",true)) }
    }
    // Its apps with their launcher entries.
    private var items=load(apps)
    private val list=object:RecyclerView(c) {
        // Touches between the apps are free spots (add()).
        override fun onTouchEvent(e:MotionEvent) = (e.actionMasked!=MotionEvent.ACTION_DOWN || findChildViewUnder(e.x,e.y)!=null) && super.onTouchEvent(e)
    }

    init {
        // A dragged app may leave the row.
        clipChildren=false
        clipToPadding=false
        val p=context.dp(Dock.pad)
        when(side) { Gravity.RIGHT -> setPadding(0,0,p,0); Gravity.LEFT -> setPadding(p,0,0,0); else -> setPadding(0,0,0,p) }
        list.clipChildren=false
        // Six apps always fit, and a swipe across the row is the Dock's own.
        list.layoutManager=object:LinearLayoutManager(context,if(vertical) RecyclerView.VERTICAL else RecyclerView.HORIZONTAL,false) {
            override fun canScrollHorizontally()=false
            override fun canScrollVertically()=false
        }
        // Equal gaps between the apps and at both ends.
        list.addItemDecoration(object:RecyclerView.ItemDecoration() {
            override fun getItemOffsets(out:Rect,v:View,rv:RecyclerView,state:RecyclerView.State) {
                val n=state.itemCount
                val gap=(rv.layoutManager!!.run { if(vertical) height else width }-n*context.dp(Dock.slot))/(n+1)
                val end=if(rv.getChildAdapterPosition(v)==n-1) gap else 0
                when {
                    vertical -> out.set(0,gap,0,end)
                    rv.layoutDirection==View.LAYOUT_DIRECTION_RTL -> out.set(end,0,gap,0)
                    else -> out.set(gap,0,end,0)
                }
            }
        })
        fun save() = keep(items.map { it.first })
        fun drop(i:Int) {
            if(i<0) return
            items.removeAt(i)
            list.adapter!!.notifyItemRemoved(i)
            list.invalidateItemDecorations()
            save()
        }
        var over=false
        val drag=ItemTouchHelper(object:ItemTouchHelper.Callback() {
            // Any direction, so the app follows the finger.
            override fun getMovementFlags(rv:RecyclerView,h:RecyclerView.ViewHolder) =
                makeMovementFlags(ItemTouchHelper.UP or ItemTouchHelper.DOWN or ItemTouchHelper.LEFT or ItemTouchHelper.RIGHT,0)
            // Started by the app's own long press, so a long press never ends as a tap.
            override fun isLongPressDragEnabled()=false
            override fun onSwiped(h:RecyclerView.ViewHolder,direction:Int) {}
            // The slot nearest the dragged app, once nearer than its own. ItemTouchHelper's default waits for the app's far edge to
            // pass the target's, which an app dropped on the last slot never does, so it ended one short.
            override fun chooseDropTarget(selected:RecyclerView.ViewHolder,targets:MutableList<RecyclerView.ViewHolder>,x:Int,y:Int):RecyclerView.ViewHolder? {
                fun away(h:RecyclerView.ViewHolder)=hypot((h.itemView.left-x).toFloat(),(h.itemView.top-y).toFloat())
                return targets.minByOrNull(::away)?.takeIf { away(it)<away(selected) }
            }
            override fun onMove(rv:RecyclerView,from:RecyclerView.ViewHolder,to:RecyclerView.ViewHolder):Boolean {
                val a=from.bindingAdapterPosition; val b=to.bindingAdapterPosition
                items.add(b,items.removeAt(a))
                rv.adapter!!.notifyItemMoved(a,b)
                rv.invalidateItemDecorations()
                rv.performHapticFeedback(HapticFeedbackConstants.SEGMENT_TICK)
                return true
            }
            override fun onSelectedChanged(h:RecyclerView.ViewHolder?,state:Int) {
                super.onSelectedChanged(h,state)
                h?.itemView?.animate()?.scaleX(Dock.lift)?.scaleY(Dock.lift)
                // A dragged app passes over the bar too.
                if(h!=null) this@DockRow.translationZ=1f
            }
            override fun onChildDraw(c:Canvas,rv:RecyclerView,h:RecyclerView.ViewHolder,dx:Float,dy:Float,state:Int,active:Boolean) {
                super.onChildDraw(c,rv,h,dx,dy,state,active)
                val target=remove ?: return
                if(!active) return
                // Moving on from the long press shows Remove.
                if(target.visibility!=View.VISIBLE) {
                    if(hypot(dx,dy)<=ViewConfiguration.get(context).scaledTouchSlop) return
                    hover(target,false)
                    target.visibility=View.VISIBLE
                }
                // Over Remove once the app's centre is past Remove's near edge, above the open Dock, towards the screen's middle.
                val toward=when(side) { Gravity.RIGHT -> -dx; Gravity.LEFT -> dx; else -> -dy }
                val now=toward>context.dp(Dock.size)/2f+context.dp(Dock.gap)+edge
                if(now==over) return
                over=now
                hover(target,over)
                target.performHapticFeedback(if(over) HapticFeedbackConstants.GESTURE_THRESHOLD_ACTIVATE else HapticFeedbackConstants.GESTURE_THRESHOLD_DEACTIVATE)
            }
            // Dropped on Remove, the app goes without flying back to its place first.
            override fun getAnimationDuration(rv:RecyclerView,type:Int,dx:Float,dy:Float) = if(over) 0L else super.getAnimationDuration(rv,type,dx,dy)
            override fun clearView(rv:RecyclerView,h:RecyclerView.ViewHolder) {
                super.clearView(rv,h)
                h.itemView.animate().scaleX(1f).scaleY(1f)
                this@DockRow.translationZ=0f
                remove?.visibility=View.INVISIBLE
                if(over) { h.itemView.alpha=0f; drop(h.bindingAdapterPosition) } else save()
                over=false
            }
        })
        list.adapter=object:RecyclerView.Adapter<RecyclerView.ViewHolder>() {
            override fun getItemCount()=items.size
            override fun onCreateViewHolder(parent:ViewGroup,type:Int) = object:RecyclerView.ViewHolder(ImageView(context).apply {
                scaleType=ImageView.ScaleType.CENTER
                // One slot along the row, as the gaps between the apps assume.
                layoutParams=RecyclerView.LayoutParams(context.dp(Dock.slot),if(vertical) context.dp(Dock.slot) else -2)
                // Unbounded, so it draws on Kinn's background; one slot wide, it stays inside the row and on the screen.
                background=RippleDrawable(ColorStateList.valueOf(ColorUtils.setAlphaComponent(ink,0x33)),null,null).apply { radius=context.dp(Dock.slot)/2 }
            }) {}
            // Moves and removals don't rebind, so each view keeps its app.
            override fun onBindViewHolder(h:RecyclerView.ViewHolder,i:Int) {
                val (pkg,info)=items[i]
                val name=info.loadLabel(context.packageManager)
                (h.itemView as ImageView).run {
                    contentDescription=name
                    setImageBitmap(context.roundIcon(info,context.dockIcon()))
                    setOnClickListener { launch(pkg) }
                    // Lifted for dragging while the finger stays down (not TalkBack's long press), with Android's long-press haptic.
                    if(!recent) setOnLongClickListener { if(isPressed) drag.startDrag(h); isPressed }
                }
            }
        }
        drag.attachToRecyclerView(list)
        addView(list,if(vertical) FrameLayout.LayoutParams(-2,-1,Gravity.CENTER) else FrameLayout.LayoutParams(-1,-2,Gravity.CENTER))
        ask?.let { hover(it,false); addView(it,FrameLayout.LayoutParams(-2,-2,Gravity.CENTER)) }
    }

    private fun load(apps:List<String>) = apps.mapNotNull { pkg -> context.entry(pkg)?.let { pkg to it } }.toMutableList()

    // The recent apps, read as the Dock opens.
    fun fill(apps:List<String>) {
        if(!recent) return

        ask?.visibility=if(Setup.done(context,Step.Usage)) View.GONE else View.VISIBLE
        items=load(apps)
        list.adapter!!.notifyDataSetChanged()
        list.invalidateItemDecorations()
    }

    // A tap on a free spot of the open Dock (along the bar, on screen) opens Kinn's app picker to add an app there.
    fun add(along:Float) {
        if(recent || context.dockApps().size>=Dock.most) return

        val at=IntArray(2)
        val i=(0 until list.childCount).map(list::getChildAt).count { v ->
            v.getLocationOnScreen(at)
            (if(vertical) at[1]+v.height/2 else at[0]+v.width/2)<along
        }
        close()
        context.startActivity(kinn().putExtra("at",i))
    }

    // Kinn's app, started anew so it reads the extra (Main).
    private fun kinn() = Intent(context,Main::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)

    // Opens an app; the Dock closes.
    private fun launch(pkg:String) {
        close()
        context.packageManager.getLaunchIntentForPackage(pkg)?.let { runCatching { context.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
    }

    // Remove's and ask's colours: tonal, or the error colours while a dragged app is over it.
    private fun hover(target:MaterialButton,over:Boolean) {
        val c=context.material()
        val (fill,ink)=(if(over) M.attr.colorErrorContainer to M.attr.colorOnErrorContainer else M.attr.colorSecondaryContainer to M.attr.colorOnSecondaryContainer)
            .let { (f,i) -> MaterialColors.getColor(c,f,0) to MaterialColors.getColor(c,i,0) }
        target.backgroundTintList=ColorStateList.valueOf(fill)
        target.setTextColor(ink)
        target.iconTint=ColorStateList.valueOf(ink)
    }
}

// Material 3 in the system's dynamic colours, for Remove.
private fun Context.material() = DynamicColors.wrapContextIfAvailable(ContextThemeWrapper(this,M.style.Theme_Material3_DayNight))
