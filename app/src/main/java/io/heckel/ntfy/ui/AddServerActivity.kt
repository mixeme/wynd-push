package io.heckel.ntfy.ui

import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.core.widget.doAfterTextChanged
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.button.MaterialButton
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import io.heckel.ntfy.R
import io.heckel.ntfy.servers.KnownServers
import io.heckel.ntfy.servers.ServerAddress
import io.heckel.ntfy.util.Log

/**
 * Форма ручного добавления сервера (редизайн 04.12.2026).
 *
 * Сервер обычно приходит от Wynd, но общий UnifiedPush-доставщик принимает
 * адрес и вручную. Адрес проверяется теми же правилами, что и в
 * подтверждении для Wynd ([ServerAddress]). Первый адрес становится
 * сервером по умолчанию; остальные только попадают в список известных.
 */
class AddServerActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.screen_add_server)

        Log.init(this)

        val knownServers = KnownServers.from(this)
        WyndBars.apply(this)
        findViewById<MaterialToolbar>(R.id.design_add_server_toolbar).setNavigationOnClickListener { finish() }

        // Клавиатура не должна закрывать «Добавить»: до Android 15 окно
        // сжимается (adjustResize), на Android 15+ окно рисуется от края до
        // края, и кнопку поднимаем над клавиатурой сами.
        val bottom = findViewById<View>(R.id.design_add_server_bottom)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            val base = bottom.paddingBottom
            ViewCompat.setOnApplyWindowInsetsListener(bottom) { view, insets ->
                val ime = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom
                val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars()).bottom
                view.updatePadding(bottom = base + maxOf(ime, bars))
                insets
            }
        }

        val layout = findViewById<TextInputLayout>(R.id.design_add_server_address_layout)
        val field = findViewById<TextInputEditText>(R.id.design_add_server_address)
        val add = {
            val address = ServerAddress.normalize(field.text?.toString())
            if (address == null) {
                layout.error = getString(R.string.server_list_invalid)
            } else {
                // Первого адреса делаем сервером по умолчанию: без него новые
                // подключения некуда направить. Остальные только попадают в список.
                if (knownServers.active() == null) {
                    knownServers.activate(address)
                } else {
                    knownServers.ensure(address)
                }
                Toast.makeText(this, getString(R.string.server_list_added), Toast.LENGTH_LONG).show()
                finish()
            }
        }
        findViewById<MaterialButton>(R.id.design_add_server_action).setOnClickListener { add() }
        field.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                add()
                true
            } else {
                false
            }
        }
        field.doAfterTextChanged { layout.error = null }
    }
}
