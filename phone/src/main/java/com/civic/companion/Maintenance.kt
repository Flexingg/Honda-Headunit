package com.civic.companion

import android.app.*
import android.content.*
import android.text.InputType
import android.widget.*
import org.json.*
import java.time.LocalDate

object Maintenance {
    private fun prefs(c:Context)=c.getSharedPreferences("maintenance",0)
    private fun entries(c:Context)=JSONArray(prefs(c).getString("items","[]"))
    private fun due(item:JSONObject,odo:Int):Boolean {
        val target=item.optInt("miles",-1)
        val date=item.optString("date")
        return (target>=0 && odo>=target) || (date.isNotBlank() && !LocalDate.parse(date).isAfter(LocalDate.now()))
    }
    fun alert(c:Context):String {
        val items=entries(c)
        val odo=prefs(c).getInt("odo",-1)
        val names=(0 until items.length()).map { items.getJSONObject(it) }.filter { due(it,odo) }.map { it.getString("name") }
        return if(names.isEmpty()) "" else "Service due  ·  "+names.joinToString(", ")
    }
    fun show(a:Activity) {
        val items=entries(a)
        val odo=prefs(a).getInt("odo",-1)
        val labels=mutableListOf("Odometer   ·   "+if(odo<0) "Set miles" else "$odo mi","+ Add service","Completed services")
        for(i in 0 until items.length()) {
            val item=items.getJSONObject(i)
            labels+=(if(due(item,odo)) "DUE   " else "")+item.getString("name")+"\n"+
                listOfNotNull(item.optInt("miles",-1).takeIf { it>=0 }?.let { "$it mi" },
                    item.optString("date").takeIf { it.isNotBlank() }).joinToString("  ·  ")
        }
        AlertDialog.Builder(a).setTitle("Maintenance").setItems(labels.toTypedArray()) { _,i ->
            when(i) {
                0 -> {
                    val v=EditText(a).apply { inputType=InputType.TYPE_CLASS_NUMBER; if(odo>=0) setText(odo.toString()) }
                    AlertDialog.Builder(a).setTitle("Current odometer in miles").setView(v).setPositiveButton("Save") { _,_ ->
                        v.text.toString().toIntOrNull()?.let { prefs(a).edit().putInt("odo",it).apply() }
                        show(a)
                    }.setNegativeButton("Cancel",null).show()
                }
                1 -> edit(a,items,-1)
                2 -> AlertDialog.Builder(a).setTitle("Completed services")
                    .setMessage(prefs(a).getString("done","No completed services")).setPositiveButton("Close",null).show()
                else -> edit(a,items,i-3)
            }
        }.setNegativeButton("Close",null).show()
    }
    private fun edit(a:Activity,items:JSONArray,i:Int) {
        val panel=LinearLayout(a).apply { orientation=LinearLayout.VERTICAL }
        val old=items.optJSONObject(i)
        fun field(label:String,value:String)=EditText(a).apply {
            hint=label; setText(value); setSingleLine(); panel.addView(this)
        }
        val title=field("Service name",old?.optString("name").orEmpty())
        val miles=field("Due at miles",old?.optInt("miles")?.takeIf { it>=0 }?.toString().orEmpty())
        miles.inputType=InputType.TYPE_CLASS_NUMBER
        val date=field("Due date YYYY-MM-DD",old?.optString("date").orEmpty())
        fun persist() { prefs(a).edit().putString("items",items.toString()).apply(); show(a) }
        val dialog=AlertDialog.Builder(a).setTitle("Service reminder").setView(panel).setPositiveButton("Save",null)
        if(i>=0) {
            dialog.setNegativeButton("Delete") { _,_-> items.remove(i); persist() }
            dialog.setNeutralButton("Done today") { _,_ ->
                val od=prefs(a).getInt("odo",-1)
                val line=LocalDate.now().toString()+"   "+items.getJSONObject(i).getString("name")+if(od>=0) "  ·  $od mi" else ""
                val past=prefs(a).getString("done","").orEmpty().lines()
                prefs(a).edit().putString("done",(listOf(line)+past).take(60).joinToString("\n")).apply()
                items.remove(i); persist()
            }
        }
        val win=dialog.show()
        win.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val name=title.text.toString().trim()
            val n=miles.text.toString().toIntOrNull() ?: -1
            val d=date.text.toString().trim()
            if(name.isBlank() || n<0 && d.isEmpty() || (d.isNotBlank() && runCatching { LocalDate.parse(d) }.isFailure)) {
                Toast.makeText(a,"Enter a name and valid mileage or date",Toast.LENGTH_LONG).show()
            } else {
                items.put(if(i<0) items.length() else i,JSONObject().put("name",name.take(70)).put("date",d).put("miles",n))
                win.dismiss()
                persist()
            }
        }
    }
}
