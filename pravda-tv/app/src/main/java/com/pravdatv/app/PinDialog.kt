package com.pravdatv.app

import android.app.Activity
import android.text.InputFilter
import android.text.InputType
import android.view.Gravity
import android.view.WindowManager
import android.widget.EditText
import androidx.appcompat.app.AlertDialog

/** asks for the parents' code. [check] returns false to say "wrong" and keep asking. */
object PinDialog {
    fun ask(activity: Activity, title: String, check: (String) -> Boolean) {
        val input = EditText(activity).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
            filters = arrayOf(InputFilter.LengthFilter(8))
            gravity = Gravity.CENTER
            textSize = 28f
            hint = "код"
        }
        val d = AlertDialog.Builder(activity)
            .setTitle(title)
            .setView(input)
            .setPositiveButton("ок", null)
            .setNegativeButton("отмена", null)
            .create()
        d.setOnShowListener {
            d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                if (check(input.text.toString())) d.dismiss()
                else { input.text.clear(); input.error = "неверный код" }
            }
            input.requestFocus()
        }
        d.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
        d.show()
    }

    /** sets a new code: typed twice */
    fun create(activity: Activity, done: (String) -> Unit) {
        val input = EditText(activity).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
            filters = arrayOf(InputFilter.LengthFilter(8))
            gravity = Gravity.CENTER
            textSize = 28f
            hint = "4–8 цифр"
        }
        var first: String? = null
        val d = AlertDialog.Builder(activity)
            .setTitle("придумайте код родителей")
            .setView(input)
            .setPositiveButton("дальше", null)
            .setNegativeButton("отмена", null)
            .create()
        d.setOnShowListener {
            d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val pin = input.text.toString()
                when {
                    first == null && !com.pravdatv.core.Parental.validPin(pin) -> input.error = "от 4 до 8 цифр"
                    first == null -> { first = pin; input.text.clear(); d.setTitle("ещё раз тот же код") }
                    pin != first -> { first = null; input.text.clear(); d.setTitle("не совпало. придумайте код заново") }
                    else -> { d.dismiss(); done(pin) }
                }
            }
            input.requestFocus()
        }
        d.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
        d.show()
    }
}
