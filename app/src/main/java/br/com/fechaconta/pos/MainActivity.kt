package br.com.fechaconta.pos

import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.inputmethod.InputMethodManager
import android.net.Uri
import android.os.Bundle
import android.util.Log
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.TimeUnit

/** Fases 1 e 2: ativação por QR Code e carregamento de configuração mínima. */
class MainActivity : AppCompatActivity() {

    companion object {
        private const val TAG = "FechaContaPOS"
    }

    private lateinit var statusText: TextView
    private lateinit var notificationText: TextView
    private lateinit var activationPanel: LinearLayout
    private lateinit var scanButton: Button
    private lateinit var loginPanel: LinearLayout
    private lateinit var pinInput: EditText
    private lateinit var loginButton: Button
    private lateinit var changeEstablishmentButton: Button
    private lateinit var waiterPanel: LinearLayout
    private lateinit var workItemsContainer: LinearLayout
    private lateinit var orderDetailPanel: LinearLayout
    private lateinit var orderItemsScroll: android.widget.ScrollView
    private lateinit var orderDetailTitle: TextView
    private lateinit var orderDetailItems: LinearLayout
    private lateinit var orderDetailAmount: TextView
    private lateinit var backToWorkItemsButton: Button
    private lateinit var payCreditButton: Button
    private lateinit var payDebitButton: Button
    private lateinit var payPixButton: Button
    private lateinit var refreshWorkItemsButton: Button
    private lateinit var tablesTabButton: Button
    private lateinit var commandsTabButton: Button
    private lateinit var tableFilters: LinearLayout
    private lateinit var allTablesFilterButton: Button
    private lateinit var freeTablesFilterButton: Button
    private lateinit var occupiedTablesFilterButton: Button
    private lateinit var printReceiptButton: Button
    private lateinit var viewAllItemsButton: Button
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .callTimeout(20, TimeUnit.SECONDS)
        .build()
    private val apiBaseUrl = "https://api.fechaconta.app" // substituir pela API real
    private var pendingPaymentAttemptId: String? = null
    private var currentOrderId: String? = null
    private var currentWorkItems = org.json.JSONArray()
    private var currentTables = org.json.JSONArray()
    private var currentOrderItems = org.json.JSONArray()
    private var showCommands = false
    private var tableFilter = "ALL"

    private val qrScanner = registerForActivityResult(ScanContract()) { result ->
        val content = result.contents
        if (content.isNullOrBlank()) {
            setBusy(false, "Nenhum QR Code foi lido. Tente novamente.")
            toast("Leitura cancelada ou QR Code não reconhecido")
            return@registerForActivityResult
        }
        showStatus("QR Code lido. Enviando para o servidor...")
        toast("QR Code lido. Validando ativação...")
        lifecycleScope.launch { activateTerminal(content.trim()) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        window.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN)
        statusText = findViewById(R.id.statusText)
        notificationText = findViewById(R.id.notificationText)
        activationPanel = findViewById(R.id.activationPanel)
        scanButton = findViewById(R.id.scanButton)
        loginPanel = findViewById(R.id.loginPanel)
        pinInput = findViewById(R.id.pinInput)
        loginButton = findViewById(R.id.loginButton)
        changeEstablishmentButton = findViewById(R.id.changeEstablishmentButton)
        waiterPanel = findViewById(R.id.waiterPanel)
        workItemsContainer = findViewById(R.id.workItemsContainer)
        orderDetailPanel = findViewById(R.id.orderDetailPanel)
        orderItemsScroll = findViewById(R.id.orderItemsScroll)
        orderItemsScroll.setOnTouchListener { view, event ->
            view.parent.requestDisallowInterceptTouchEvent(true)
            if (event.actionMasked == android.view.MotionEvent.ACTION_UP ||
                event.actionMasked == android.view.MotionEvent.ACTION_CANCEL) {
                view.parent.requestDisallowInterceptTouchEvent(false)
            }
            false
        }
        orderDetailTitle = findViewById(R.id.orderDetailTitle)
        orderDetailItems = findViewById(R.id.orderDetailItems)
        orderDetailAmount = findViewById(R.id.orderDetailAmount)
        backToWorkItemsButton = findViewById(R.id.backToWorkItemsButton)
        payCreditButton = findViewById(R.id.payCreditButton)
        payDebitButton = findViewById(R.id.payDebitButton)
        payPixButton = findViewById(R.id.payPixButton)
        refreshWorkItemsButton = findViewById(R.id.refreshWorkItemsButton)
        tablesTabButton = findViewById(R.id.tablesTabButton)
        commandsTabButton = findViewById(R.id.commandsTabButton)
        tableFilters = findViewById(R.id.tableFilters)
        allTablesFilterButton = findViewById(R.id.allTablesFilterButton)
        freeTablesFilterButton = findViewById(R.id.freeTablesFilterButton)
        occupiedTablesFilterButton = findViewById(R.id.occupiedTablesFilterButton)
        printReceiptButton = findViewById(R.id.printReceiptButton)
        viewAllItemsButton = findViewById(R.id.viewAllItemsButton)
        findViewById<View>(R.id.rootScroll).requestFocus()
        styleBrandControls()
        scanButton.setOnClickListener { launchQrScanner() }
        loginButton.setOnClickListener {
            lifecycleScope.launch { loginOperator(pinInput.text?.toString().orEmpty()) }
        }
        changeEstablishmentButton.setOnClickListener { confirmChangeEstablishment() }
        backToWorkItemsButton.setOnClickListener {
            orderDetailPanel.visibility = View.GONE
            workItemsContainer.visibility = View.VISIBLE
            tableFilters.visibility = if (showCommands) View.GONE else View.VISIBLE
            lifecycleScope.launch { loadWorkItems() }
        }
        payCreditButton.setOnClickListener { lifecycleScope.launch { createPaymentAttempt("CREDIT") } }
        payDebitButton.setOnClickListener { lifecycleScope.launch { createPaymentAttempt("DEBIT") } }
        payPixButton.setOnClickListener { lifecycleScope.launch { createPaymentAttempt("PIX") } }
        refreshWorkItemsButton.setOnClickListener { lifecycleScope.launch { loadWorkItems() } }
        tablesTabButton.setOnClickListener { showCommands = false; tableFilters.visibility = View.VISIBLE; renderWorkItems(currentWorkItems) }
        commandsTabButton.setOnClickListener { showCommands = true; tableFilters.visibility = View.GONE; renderWorkItems(currentWorkItems) }
        allTablesFilterButton.setOnClickListener { tableFilter = "ALL"; renderSalon(currentTables) }
        freeTablesFilterButton.setOnClickListener { tableFilter = "FREE"; renderSalon(currentTables) }
        occupiedTablesFilterButton.setOnClickListener { tableFilter = "OCCUPIED"; renderSalon(currentTables) }
        printReceiptButton.setOnClickListener { printReceipt() }
        viewAllItemsButton.setOnClickListener { showAllItemsDialog() }

        val savedSession = getSharedPreferences("terminal_session", MODE_PRIVATE)
            .getString("terminal_session_token", null)
        if (!savedSession.isNullOrBlank()) {
            activationPanel.visibility = android.view.View.GONE
            scanButton.visibility = android.view.View.GONE
            setBusy(true, "Terminal ativado. Restaurando configuração...")
            lifecycleScope.launch { loadInitialConfiguration(savedSession) }
        } else {
            activationPanel.visibility = android.view.View.VISIBLE
            scanButton.visibility = android.view.View.VISIBLE
        }
        handleStoneIntent(intent)
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleStoneIntent(intent)
    }

    private fun handleStoneIntent(intent: Intent?) {
        val attemptId = pendingPaymentAttemptId
            ?: getSharedPreferences("stone_payment", MODE_PRIVATE).getString("attempt_id", null)
        if (attemptId.isNullOrBlank() || intent == null) return
        val result = StonePaymentGateway.parseResult(intent, attemptId) ?: return
        pendingPaymentAttemptId = attemptId
        lifecycleScope.launch { sendStoneResult(result) }
    }

    /** Chamar somente com uma PaymentAttempt criada e validada pelo backend. */
    private fun startStonePayment(attempt: PaymentAttempt) {
        pendingPaymentAttemptId = attempt.paymentAttemptId
        getSharedPreferences("stone_payment", MODE_PRIVATE).edit()
            .putString("attempt_id", attempt.paymentAttemptId)
            .putString("order_id", attempt.orderId)
            .putLong("amount_cents", attempt.amountCents)
            .putString("stone_order_reference", attempt.stoneOrderReference)
            .apply()
        try {
            StonePaymentGateway(this).startPayment(attempt)
            showStatus("Aguardando pagamento no aplicativo Stone...")
        } catch (error: StonePaymentUnavailableException) {
            pendingPaymentAttemptId = null
            showStatus(error.message ?: "Aplicativo Stone indisponível")
        }
    }

    private suspend fun sendStoneResult(result: StonePaymentResult) {
        val paymentPrefs = getSharedPreferences("stone_payment", MODE_PRIVATE)
        val userToken = getSharedPreferences("waiter_session", MODE_PRIVATE).getString("user_session_token", null)
        val orderId = paymentPrefs.getString("order_id", null)
        val amountCents = paymentPrefs.getLong("amount_cents", -1L)
        if (userToken.isNullOrBlank() || orderId.isNullOrBlank() || amountCents <= 0) {
            showStatus("Retorno Stone recebido, mas a tentativa local não foi encontrada")
            return
        }
        showStatus(if (result.success) "Pagamento aprovado. Confirmando no servidor..." else "Pagamento não aprovado. Registrando resultado...")
        val response = withContext(Dispatchers.IO) {
            runCatching {
                val payload = JSONObject().apply {
                    put("status", if (result.success) "APPROVED" else "DECLINED")
                    put("code", result.code ?: "")
                    put("amount", amountCents)
                    put("stoneOrderId", paymentPrefs.getString("stone_order_reference", result.orderId ?: orderId) ?: orderId)
                    put("atk", result.atk ?: JSONObject.NULL)
                    put("itk", result.itk ?: JSONObject.NULL)
                    put("authorizationCode", result.authorizationCode ?: JSONObject.NULL)
                    put("brand", result.brand ?: JSONObject.NULL)
                    put("transactionType", result.transactionType ?: JSONObject.NULL)
                    put("message", result.message ?: JSONObject.NULL)
                }
                val request = Request.Builder()
                    .url("$apiBaseUrl/api/stone-terminals/payment-attempts/${Uri.encode(result.paymentAttemptId)}/result")
                    .post(payload.toString().toRequestBody("application/json".toMediaType()))
                    .header("Accept", "application/json")
                    .header("Content-Type", "application/json")
                    .header("Authorization", "Bearer $userToken")
                    .build()
                httpClient.newCall(request).execute().use { responseBody ->
                    val raw = responseBody.body?.string().orEmpty()
                    if (!responseBody.isSuccessful) error(runCatching { JSONObject(raw).optString("error") }.getOrNull().orEmpty().ifBlank { "Falha ao confirmar pagamento (${responseBody.code})" })
                    JSONObject(raw)
                }
            }
        }
        response.onSuccess { json ->
            paymentPrefs.edit().clear().apply()
            pendingPaymentAttemptId = null
            setBusy(false, if (json.optString("status") == "APPROVED") "Pagamento aprovado e confirmado" else "Pagamento recusado registrado")
            lifecycleScope.launch { loadWorkItems() }
        }.onFailure { error ->
            setBusy(false, "Resultado recebido, mas ainda não confirmado")
            toast(error.message ?: "Falha ao confirmar o resultado no servidor. Tente atualizar.")
        }
    }

    private fun launchQrScanner() {
        val options = ScanOptions().apply {
            setDesiredBarcodeFormats(ScanOptions.QR_CODE)
            setPrompt("Aponte a câmera para o QR Code de ativação")
            setBeepEnabled(false)
            setOrientationLocked(true)
        }
        qrScanner.launch(options)
    }

    private suspend fun activateTerminal(qrContent: String) {
        setBusy(true, "Validando ativação...")
        toast("Conectando ao servidor de ativação...")
        val result = withContext(Dispatchers.IO) {
            runCatching {
                val deviceId = getOrCreateDeviceId()
                val payload = JSONObject().apply {
                    put("activationToken", extractActivationToken(qrContent))
                    put("deviceId", deviceId)
                    put("terminalSerial", readTerminalSerial())
                    put("model", "SUNMI_P2_B")
                    put("appVersion", BuildConfig.VERSION_NAME)
                }
                val request = Request.Builder()
                    .url("$apiBaseUrl/api/stone-terminals/activate")
                    .post(payload.toString().toRequestBody("application/json".toMediaType()))
                    .header("Accept", "application/json")
                    .header("Content-Type", "application/json")
                    .header("X-Device-Id", deviceId)
                    .build()
                httpClient.newCall(request).execute().use { response ->
                    val raw = response.body?.string().orEmpty()
                    Log.i(TAG, "Ativação HTTP ${response.code}; corpo=${raw.take(300)}")
                    if (!response.isSuccessful) {
                        val message = runCatching {
                            val errorJson = JSONObject(raw)
                            errorJson.optString("message")
                                .ifBlank { errorJson.optString("error") }
                        }
                            .getOrNull().orEmpty()
                        error(message.ifBlank { "Ativação recusada pelo servidor (HTTP ${response.code})" })
                    }
                    check(raw.isNotBlank()) { "Servidor respondeu vazio (HTTP ${response.code})" }
                    parseActivationResponse(raw)
                }
            }
        }

        try {
            val activation = result.getOrThrow()
            saveActivation(activation)
            setBusy(true, "Ativação aceita. Carregando configuração...")
            showStatus("Terminal ativado para ${activation.companyName}. Carregando dados...")
            lifecycleScope.launch { loadInitialConfiguration(activation.sessionToken) }
        } catch (error: Throwable) {
            val message = error.message?.ifBlank { null } ?: "Não foi possível concluir a ativação"
            Log.e(TAG, "Falha no pós-processamento da ativação", error)
            setBusy(false, message)
            toast(message)
        }
    }

    private suspend fun loadInitialConfiguration(sessionToken: String) {
        showStatus("Sessão recebida. Consultando configuração do estabelecimento...")
        val result = withContext(Dispatchers.IO) {
            runCatching {
                val request = Request.Builder()
                    .url("$apiBaseUrl/api/stone-terminals/me")
                    .get()
                    .header("Accept", "application/json")
                    .header("Authorization", "Bearer $sessionToken")
                    .build()
                httpClient.newCall(request).execute().use { response ->
                    val raw = response.body?.string().orEmpty()
                    if (response.code == 401) error("STONE_TERMINAL_SESSION_INVALID")
                    if (!response.isSuccessful) error("Falha ao carregar configuração (${response.code})")
                    check(raw.isNotBlank()) { "Configuração respondeu vazia (HTTP ${response.code})" }
                    parseTerminalConfiguration(raw)
                }
            }
        }

        result.onSuccess { config ->
            saveConfiguration(config)
            setBusy(false, "Pronto: ${config.companyName} · ${config.tablesCount} mesas · ${config.commandsCount} comandas")
            activationPanel.visibility = View.GONE
            scanButton.visibility = android.view.View.GONE
            loginPanel.visibility = View.VISIBLE
            pinInput.clearFocus()
        }.onFailure { error ->
            val message = error.message ?: "Não foi possível carregar a configuração"
            Log.e(TAG, "Falha na configuração", error)
            if (error.message == "STONE_TERMINAL_SESSION_INVALID") {
                clearActivation()
                activationPanel.visibility = View.VISIBLE
                scanButton.visibility = android.view.View.VISIBLE
                setBusy(false, "Sessão expirada. Leia um novo QR Code para ativar.")
            } else {
                activationPanel.visibility = View.VISIBLE
                setBusy(false, message)
            }
            loginPanel.visibility = android.view.View.GONE
            if (error.message != "STONE_TERMINAL_SESSION_INVALID") toast(message)
        }
    }

    private suspend fun loginOperator(pin: String) {
        if (!pin.matches(Regex("\\d{4}"))) {
            toast("Informe um PIN de 4 dígitos")
            return
        }
        val sessionToken = getSharedPreferences("terminal_session", MODE_PRIVATE)
            .getString("terminal_session_token", null)
        if (sessionToken.isNullOrBlank()) {
            toast("Ative o terminal antes de entrar")
            return
        }
        setBusy(true, "Validando usuário...")
        val result = withContext(Dispatchers.IO) {
            runCatching {
                val payload = JSONObject().put("pin", pin)
                val request = Request.Builder()
                    .url("$apiBaseUrl/api/stone-terminals/login")
                    .post(payload.toString().toRequestBody("application/json".toMediaType()))
                    .header("Accept", "application/json")
                    .header("Content-Type", "application/json")
                    .header("Authorization", "Bearer $sessionToken")
                    .build()
                httpClient.newCall(request).execute().use { response ->
                    val raw = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        val code = runCatching { JSONObject(raw).optString("error") }.getOrNull().orEmpty()
                        error(code.ifBlank { "PIN recusado" })
                    }
                    val json = JSONObject(raw)
                    check(json.optBoolean("authenticated", false)) { "Usuário não autenticado" }
                    json
                }
            }
        }
        result.onSuccess { json ->
            val name = json.optString("name", "Usuário")
            val role = json.optString("role", "waiter")
            val userSessionToken = json.optString("userSessionToken").trim()
            if (userSessionToken.isBlank()) {
                setBusy(false, "O servidor não retornou a sessão do garçom")
                toast("Não foi possível iniciar a sessão do garçom")
                return@onSuccess
            }
            getSharedPreferences("waiter_session", MODE_PRIVATE).edit()
                .putString("user_session_token", userSessionToken)
                .putString("user_id", json.optString("userId"))
                .putString("user_name", name)
                .putString("role", role)
                .commit()
            pinInput.text?.clear()
            hideKeyboard()
            pinInput.clearFocus()
            loginPanel.visibility = View.GONE
            waiterPanel.visibility = View.VISIBLE
            orderDetailPanel.visibility = View.GONE
            notificationText.visibility = View.GONE
            setBusy(false, "Olá, $name · perfil $role")
            lifecycleScope.launch { loadWorkItems() }
        }.onFailure { error ->
            setBusy(false, "PIN não autorizado")
            toast(error.message ?: "Não foi possível autenticar")
        }
    }

    private fun confirmChangeEstablishment() {
        hideKeyboard()
        android.app.AlertDialog.Builder(this)
            .setTitle("Trocar estabelecimento?")
            .setMessage("A ativação atual será removida deste terminal. Para usar outro estabelecimento, você precisará ler um novo QR Code.")
            .setNegativeButton("Cancelar", null)
            .setPositiveButton("Trocar") { _, _ -> changeEstablishment() }
            .show()
    }

    private fun changeEstablishment() {
        clearActivation()
        getSharedPreferences("waiter_session", MODE_PRIVATE).edit().clear().commit()
        currentOrderId = null
        currentOrderItems = org.json.JSONArray()
        currentWorkItems = org.json.JSONArray()
        currentTables = org.json.JSONArray()
        pinInput.text?.clear()
        orderDetailPanel.visibility = View.GONE
        waiterPanel.visibility = View.GONE
        loginPanel.visibility = View.GONE
        activationPanel.visibility = View.VISIBLE
        scanButton.visibility = View.VISIBLE
        notificationText.visibility = View.GONE
        setBusy(false, "Leia o QR Code do novo estabelecimento")
    }

    private suspend fun loadWorkItems() {
        val userSessionToken = getSharedPreferences("waiter_session", MODE_PRIVATE)
            .getString("user_session_token", null)
        if (userSessionToken.isNullOrBlank()) {
            loginPanel.visibility = View.VISIBLE
            waiterPanel.visibility = View.GONE
            return
        }
        setBusy(true, "Carregando mesas e comandas pendentes...")
        val result = withContext(Dispatchers.IO) {
            runCatching {
                fun getJson(path: String): JSONObject {
                    val request = Request.Builder()
                        .url("$apiBaseUrl$path")
                        .get()
                        .header("Accept", "application/json")
                        .header("Authorization", "Bearer $userSessionToken")
                        .build()
                    return httpClient.newCall(request).execute().use { response ->
                        val raw = response.body?.string().orEmpty()
                        if (!response.isSuccessful) {
                            val code = runCatching { JSONObject(raw).optString("error") }.getOrNull().orEmpty()
                            error(code.ifBlank { "Falha ao carregar dados (${response.code})" })
                        }
                        JSONObject(raw)
                    }
                }
                val salon = getJson("/api/stone-terminals/tables")
                val workItems = getJson("/api/stone-terminals/work-items")
                Pair(
                    salon.optJSONArray("tables") ?: org.json.JSONArray(),
                    workItems.optJSONArray("items") ?: org.json.JSONArray(),
                )
            }
        }
        result.onSuccess { (tables, workItems) ->
            currentTables = tables
            currentWorkItems = workItems
            renderWorkItems(workItems)
            setBusy(false, if (tables.length() == 0 && workItems.length() == 0) "Nenhuma mesa ou comanda pendente" else "Selecione uma mesa ou comanda")
        }.onFailure { error ->
            setBusy(false, "Não foi possível carregar as mesas e comandas")
            toast(error.message ?: "Erro ao carregar pedidos")
            if (error.message == "STONE_USER_SESSION_INVALID") {
                getSharedPreferences("waiter_session", MODE_PRIVATE).edit().clear().commit()
                waiterPanel.visibility = View.GONE
                loginPanel.visibility = View.VISIBLE
            }
        }
    }

    private fun renderWorkItems(items: org.json.JSONArray) {
        workItemsContainer.removeAllViews()
        orderDetailPanel.visibility = View.GONE
        workItemsContainer.visibility = View.VISIBLE

        if (!showCommands) {
            renderSalon(currentTables)
            styleTab(tablesTabButton, true)
            styleTab(commandsTabButton, false)
            styleTableFilterButtons()
            return
        }

        for (index in 0 until items.length()) {
            val item = items.optJSONObject(index) ?: continue
            if (!item.optBoolean("isComanda", false)) continue
            val orderId = item.optString("orderId")
            val tableId = item.optString("tableId").takeIf { it.isNotBlank() && it != "null" }
            val label = "Comanda ${tableId ?: orderId}"
            val customer = item.optString("customerName").takeIf { it.isNotBlank() && it != "null" }
            val subtitle = listOfNotNull(customer, "Pedido $orderId").joinToString(" · ")
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(18, 14, 18, 14)
                background = GradientDrawable().apply {
                    cornerRadius = 18f
                    setColor(Color.rgb(255, 255, 255))
                    setStroke(2, Color.rgb(3, 5, 5))
                }
                setOnClickListener { lifecycleScope.launch { loadOrderDetail(orderId, label) } }
                contentDescription = "Abrir $label"
            }
            card.addView(TextView(this).apply {
                text = label
                setTextColor(Color.rgb(23, 50, 77))
                textSize = 19f
                setTypeface(null, android.graphics.Typeface.BOLD)
            })
            card.addView(TextView(this).apply {
                text = subtitle
                setTextColor(Color.rgb(83, 103, 122))
                textSize = 13f
                setPadding(0, 4, 0, 2)
            })
            card.addView(TextView(this).apply {
                text = formatCurrency(item.optDouble("amount", 0.0))
                setTextColor(Color.rgb(22, 160, 133))
                textSize = 20f
                setTypeface(null, android.graphics.Typeface.BOLD)
            })
            workItemsContainer.addView(card, LinearLayout.LayoutParams(-1, -2).apply {
                setMargins(0, 0, 0, 12)
            })
            card.alpha = 0f
            card.translationY = 8f
            card.animate().alpha(1f).translationY(0f).setDuration(320L).setStartDelay(index * 35L).start()
        }
        val hasItems = (0 until items.length()).any { items.optJSONObject(it)?.optBoolean("isComanda", false) == true }
        if (!hasItems) workItemsContainer.addView(TextView(this).apply {
            text = "Nenhuma comanda pendente"
            setTextColor(Color.rgb(83, 103, 122))
            textSize = 16f
            setPadding(8, 18, 8, 18)
        })
        styleTab(commandsTabButton, showCommands)
        styleTab(tablesTabButton, false)
    }

    private fun renderSalon(tables: org.json.JSONArray) {
        // Os filtros chamam este método diretamente. Limpar antes de renderizar
        // evita empilhar outra grade abaixo da anterior a cada toque.
        workItemsContainer.removeAllViews()
        val allTables = (0 until tables.length()).mapNotNull { tables.optJSONObject(it) }
        val occupiedCount = allTables.count { isOccupiedTable(it) }
        val freeCount = (allTables.size - occupiedCount).coerceAtLeast(0)
        val filteredTables = allTables.filter { table ->
            when (tableFilter) {
                "FREE" -> !isOccupiedTable(table)
                "OCCUPIED" -> isOccupiedTable(table)
                else -> true
            }
        }

        val summaryRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            weightSum = 3f
        }
        summaryRow.addView(createSummaryCard("MESAS OCUPADAS", occupiedCount, Color.rgb(217, 119, 6), true),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { setMargins(0, 0, 5, 0) })
        summaryRow.addView(createSummaryCard("MESAS LIVRES", freeCount, Color.rgb(100, 116, 139), false),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { setMargins(5, 0, 5, 0) })
        summaryRow.addView(createSummaryCard("TODAS", allTables.size, Color.rgb(3, 5, 5), false),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { setMargins(5, 0, 0, 0) })
        workItemsContainer.addView(summaryRow)

        val grid = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 14, 0, 0)
        }
        var row: LinearLayout? = null
        for ((index, table) in filteredTables.withIndex()) {
            if (index % 4 == 0) {
                row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    weightSum = 4f
                }
                grid.addView(row, LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    setMargins(0, 0, 0, 8)
                })
            }
            val card = createTableCard(table, index)
            row?.addView(card, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                setMargins(if (index % 4 == 0) 0 else 4, 0, 4, 0)
            })
        }
        if (filteredTables.isEmpty()) {
            workItemsContainer.addView(TextView(this).apply {
                text = if (tableFilter == "FREE") "Nenhuma mesa livre" else "Nenhuma mesa ocupada"
                setTextColor(Color.rgb(83, 103, 122))
                textSize = 16f
                setPadding(8, 18, 8, 18)
            })
        }
        workItemsContainer.addView(grid)
        styleTableFilterButtons()
    }

    private fun createSummaryCard(title: String, count: Int, accent: Int, occupied: Boolean): View {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = android.view.Gravity.CENTER
            setPadding(10, 10, 10, 9)
            background = GradientDrawable().apply {
                cornerRadius = 22f
                if (occupied) {
                    colors = intArrayOf(Color.rgb(255, 251, 235), Color.rgb(254, 243, 199))
                    orientation = GradientDrawable.Orientation.TL_BR
                    setStroke(2, accent)
                } else {
                    setColor(if (title == "TODAS") Color.rgb(3, 5, 5) else Color.WHITE)
                    setStroke(1, if (title == "TODAS") Color.rgb(3, 5, 5) else Color.rgb(213, 221, 217))
                }
            }
        }
        card.addView(TextView(this).apply {
            text = title
            gravity = android.view.Gravity.CENTER
            textSize = 10f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(if (title == "TODAS") Color.WHITE else accent)
        })
        card.addView(TextView(this).apply {
            text = count.toString()
            gravity = android.view.Gravity.CENTER
            textSize = 28f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(if (title == "TODAS") Color.rgb(143, 246, 7) else Color.rgb(3, 5, 5))
        })
        return card
    }

    private fun createTableCard(table: JSONObject, position: Int): View {
        val number = table.optInt("number", 0).takeIf { it > 0 }
            ?: extractTableNumber(table.optString("id"))
            ?: position + 1
        val occupied = isOccupiedTable(table)
        val label = table.optString("name").ifBlank { "Mesa ${number.toString().padStart(2, '0')}" }
        val card = TableCardLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = android.view.Gravity.CENTER_VERTICAL
            setPadding(10, 10, 10, 9)
            background = GradientDrawable().apply {
                cornerRadius = 18f
                if (occupied) {
                    colors = intArrayOf(Color.rgb(255, 251, 235), Color.rgb(254, 243, 199))
                    orientation = GradientDrawable.Orientation.TL_BR
                    setStroke(2, Color.rgb(217, 119, 6))
                } else {
                    setColor(Color.rgb(232, 237, 235))
                    setStroke(1, Color.rgb(213, 221, 217))
                }
            }
            contentDescription = "$label ${if (occupied) "ocupada" else "livre"}"
            setOnClickListener {
                val orderId = table.optString("orderId")
                if (occupied && orderId.isNotBlank() && orderId != "null") {
                    lifecycleScope.launch { loadOrderDetail(orderId, "Mesa ${number.toString().padStart(2, '0')}") }
                } else {
                    showStatus("Mesa ${number.toString().padStart(2, '0')} livre")
                }
            }
        }
        val titleRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
        }
        titleRow.addView(TextView(this).apply {
            text = number.toString().padStart(2, '0')
            textSize = 25f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(Color.rgb(3, 5, 5))
        }, LinearLayout.LayoutParams(0, -2, 1f))
        titleRow.addView(TextView(this).apply {
            text = if (occupied) "OCUPADA" else "LIVRE"
            textSize = 9f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(if (occupied) Color.WHITE else Color.rgb(100, 116, 139))
            setPadding(5, 3, 5, 3)
            background = GradientDrawable().apply {
                cornerRadius = 10f
                setColor(if (occupied) Color.rgb(217, 119, 6) else Color.TRANSPARENT)
            }
        })
        card.addView(titleRow)
        card.addView(TextView(this).apply {
            text = if (occupied) formatCurrency(table.optDouble("amount", 0.0)) else "—"
            textSize = 14f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(if (occupied) Color.rgb(3, 5, 5) else Color.rgb(100, 116, 139))
            setPadding(0, 12, 0, 0)
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        })
        return card
    }

    private fun extractTableNumber(value: String): Int? {
        val digits = Regex("\\d+").find(value)?.value ?: return null
        return digits.toIntOrNull()
    }

    private fun isOccupiedTable(table: JSONObject): Boolean {
        val status = table.optString("status").trim().lowercase()
        return status in setOf("occupied", "ocupada", "ocupado", "busy", "open") ||
            table.optInt("itemsCount", 0) > 0 ||
            table.optDouble("amount", 0.0) > 0.0
    }

    private suspend fun loadOrderDetail(orderId: String, label: String) {
        val userSessionToken = getSharedPreferences("waiter_session", MODE_PRIVATE)
            .getString("user_session_token", null)
        if (userSessionToken.isNullOrBlank()) return
        setBusy(true, "Consultando detalhes da conta...")
        val result = withContext(Dispatchers.IO) {
            runCatching {
                val request = Request.Builder()
                    .url("$apiBaseUrl/api/stone-terminals/work-items/${Uri.encode(orderId)}")
                    .get()
                    .header("Accept", "application/json")
                    .header("Authorization", "Bearer $userSessionToken")
                    .build()
                httpClient.newCall(request).execute().use { response ->
                    val raw = response.body?.string().orEmpty()
                    if (!response.isSuccessful) error("Não foi possível consultar a conta (${response.code})")
                    JSONObject(raw).getJSONObject("order")
                }
            }
        }
        result.onSuccess { order ->
            orderDetailItems.removeAllViews()
            val items = order.optJSONArray("items") ?: org.json.JSONArray()
            currentOrderItems = items
            val previewCount = if (items.length() > 4) 3 else items.length()
            for (index in 0 until previewCount) {
                val item = items.optJSONObject(index) ?: continue
                orderDetailItems.addView(createCompactItemView(item, index))
            }
            viewAllItemsButton.visibility = if (items.length() > previewCount) View.VISIBLE else View.GONE
            if (items.length() > previewCount) {
                viewAllItemsButton.text = "Ver itens (${items.length()})"
            }
            orderDetailTitle.text = label
            currentOrderId = order.optString("id")
            if (orderDetailItems.childCount == 0) {
                orderDetailItems.addView(TextView(this).apply {
                    text = "Nenhum item ativo"
                    setTextColor(Color.rgb(83, 103, 122))
                    textSize = 16f
                    setPadding(14, 12, 14, 12)
                })
            }
            orderDetailAmount.text = "Valor Total: ${formatCurrency(order.optDouble("amount", 0.0))}"
            orderItemsScroll.scrollTo(0, 0)
            workItemsContainer.visibility = View.GONE
            tableFilters.visibility = View.GONE
            orderDetailPanel.visibility = View.VISIBLE
            setBusy(false, "Conta consultada")
        }.onFailure { error ->
            setBusy(false, "Não foi possível consultar a conta")
            toast(error.message ?: "Erro ao consultar detalhes")
        }
    }

    private fun createCompactItemView(item: JSONObject, index: Int): View {
        val quantity = item.optInt("quantity", 1).coerceAtLeast(1)
        val lineTotal = item.optDouble("price", 0.0)
        return TextView(this).apply {
            text = "${quantity}x ${item.optString("name", "Item")}  —  ${formatCurrency(lineTotal)}"
            setTextColor(Color.rgb(23, 50, 77))
            textSize = 13f
            setPadding(12, 10, 12, 10)
            setBackgroundColor(if (index % 2 == 0) Color.rgb(220, 235, 226) else Color.WHITE)
        }
    }

    private fun showAllItemsDialog() {
        val dialog = android.app.Dialog(this)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(20, 24, 20, 20)
            setBackgroundColor(Color.rgb(244, 247, 245))
        }
        root.addView(TextView(this).apply {
            text = "Itens lançados"
            textSize = 23f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(Color.rgb(3, 5, 5))
            setPadding(0, 0, 0, 14)
        })

        val itemsContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        for (index in 0 until currentOrderItems.length()) {
            val item = currentOrderItems.optJSONObject(index) ?: continue
            val quantity = item.optInt("quantity", 1).coerceAtLeast(1)
            val lineTotal = item.optDouble("price", 0.0)
            val unitPrice = lineTotal / quantity
            val itemCard = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(14, 12, 14, 12)
                setBackgroundColor(if (index % 2 == 0) Color.rgb(220, 235, 226) else Color.WHITE)
            }
            itemCard.addView(TextView(this).apply {
                text = "${quantity}x ${item.optString("name", "Item")}"
                textSize = 16f
                setTypeface(null, android.graphics.Typeface.BOLD)
                setTextColor(Color.rgb(23, 50, 77))
            })
            itemCard.addView(TextView(this).apply {
                text = "Valor unitário: ${formatCurrency(unitPrice)}"
                textSize = 13f
                setTextColor(Color.rgb(83, 103, 122))
                setPadding(0, 5, 0, 0)
            })
            itemCard.addView(TextView(this).apply {
                text = "Valor total: ${formatCurrency(lineTotal)}"
                textSize = 15f
                setTypeface(null, android.graphics.Typeface.BOLD)
                setTextColor(Color.rgb(3, 5, 5))
                setPadding(0, 3, 0, 0)
            })
            itemsContainer.addView(itemCard, LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                setMargins(0, if (index == 0) 0 else 6, 0, 0)
            })
        }

        val scroll = android.widget.ScrollView(this).apply {
            isFillViewport = true
            addView(itemsContainer)
        }
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(TextView(this).apply {
            text = "Valor da conta: ${formatCurrency(currentOrderItemsSum())}"
            textSize = 18f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(Color.rgb(3, 5, 5))
            setPadding(0, 14, 0, 8)
        })
        root.addView(Button(this).apply {
            text = "Voltar"
            setOnClickListener { dialog.dismiss() }
        }, LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT))

        dialog.setContentView(root)
        dialog.setOnShowListener {
            dialog.window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }
        dialog.show()
        dialog.window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
    }

    private fun currentOrderItemsSum(): Double {
        var total = 0.0
        for (index in 0 until currentOrderItems.length()) {
            total += currentOrderItems.optJSONObject(index)?.optDouble("price", 0.0) ?: 0.0
        }
        return total
    }

    private suspend fun createPaymentAttempt(paymentMethod: String) {
        val userSessionToken = getSharedPreferences("waiter_session", MODE_PRIVATE)
            .getString("user_session_token", null)
        val orderId = currentOrderId
        if (userSessionToken.isNullOrBlank() || orderId.isNullOrBlank()) {
            toast("Selecione uma conta antes de escolher o pagamento")
            return
        }
        setBusy(true, "Validando valor oficial e criando tentativa...")
        val result = withContext(Dispatchers.IO) {
            runCatching {
                val idempotencyKey = UUID.randomUUID().toString()
                val payload = JSONObject().apply {
                    put("orderId", orderId)
                    put("paymentMethod", paymentMethod)
                    put("idempotencyKey", idempotencyKey)
                }
                val request = Request.Builder()
                    .url("$apiBaseUrl/api/stone-terminals/payment-attempts")
                    .post(payload.toString().toRequestBody("application/json".toMediaType()))
                    .header("Accept", "application/json")
                    .header("Content-Type", "application/json")
                    .header("Authorization", "Bearer $userSessionToken")
                    .header("Idempotency-Key", idempotencyKey)
                    .build()
                httpClient.newCall(request).execute().use { response ->
                    val raw = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        val code = runCatching { JSONObject(raw).optString("error") }.getOrNull().orEmpty()
                        error(code.ifBlank { "Não foi possível criar a tentativa (${response.code})" })
                    }
                    JSONObject(raw)
                }
            }
        }
        result.onSuccess { attempt ->
            val paymentAttempt = PaymentAttempt(
                paymentAttemptId = attempt.optString("paymentAttemptId"),
                amountCents = attempt.optLong("amountCents", Math.round(attempt.optDouble("amount", 0.0) * 100)),
                transactionType = when (paymentMethod) {
                    "DEBIT" -> TransactionType.DEBIT
                    "PIX" -> TransactionType.INSTANT_PAYMENT
                    else -> TransactionType.CREDIT
                },
                orderId = orderId,
                stoneOrderReference = attempt.optString("stoneOrderReference").ifBlank { null },
            )
            startStonePayment(paymentAttempt)
            setBusy(false, "Aguardando pagamento Stone · ${formatCurrency(attempt.optDouble("amount", 0.0))}")
        }.onFailure { error ->
            setBusy(false, "Pagamento não iniciado")
            toast(error.message ?: "Não foi possível criar a tentativa de pagamento")
        }
    }

    private fun formatCurrency(value: Double): String =
        java.text.NumberFormat.getCurrencyInstance(java.util.Locale("pt", "BR")).format(value)

    private fun styleBrandControls() {
        val neon = ColorStateList.valueOf(Color.rgb(143, 246, 7))
        scanButton.backgroundTintList = neon
        loginButton.backgroundTintList = neon
        printReceiptButton.backgroundTintList = neon
        payCreditButton.backgroundTintList = neon
        payDebitButton.backgroundTintList = neon
        payPixButton.backgroundTintList = neon
        listOf(scanButton, loginButton, printReceiptButton, payCreditButton, payDebitButton, payPixButton)
            .forEach { it.setTextColor(Color.rgb(3, 5, 5)) }
        styleTab(tablesTabButton, true)
        styleTab(commandsTabButton, false)
        styleTableFilterButtons()
    }

    private fun styleTab(button: Button, active: Boolean) {
        button.backgroundTintList = ColorStateList.valueOf(
            if (active) Color.rgb(143, 246, 7) else Color.rgb(231, 236, 233)
        )
        button.setTextColor(Color.rgb(3, 5, 5))
        button.alpha = if (active) 1f else 0.72f
    }

    private fun styleTableFilterButtons() {
        styleTab(allTablesFilterButton, tableFilter == "ALL")
        styleTab(freeTablesFilterButton, tableFilter == "FREE")
        styleTab(occupiedTablesFilterButton, tableFilter == "OCCUPIED")
    }

    private fun printReceipt() {
        val orderId = currentOrderId ?: return
        showStatus("Comprovante preparado para a conta $orderId")
        toast("A impressão nativa será conectada à impressora Stone na próxima etapa")
    }

    private fun extractActivationToken(qrContent: String): String {
        val content = qrContent.trim()
        runCatching {
            val json = JSONObject(content)
            json.optString("activationToken").trim().ifBlank { null }
        }.getOrNull()?.let { return it }

        runCatching {
            val uri = Uri.parse(content)
            uri.getQueryParameter("token")?.trim()?.ifBlank { null }
        }.getOrNull()?.let { return it }

        return content
    }

    private fun parseActivationResponse(raw: String): ActivationResponse {
        val json = JSONObject(raw)
        check(json.optBoolean("activated", true)) { json.optString("message", "Ativação recusada") }
        val sessionToken = json.optString("terminalSessionToken").trim()
        check(sessionToken.isNotBlank()) { "Servidor não retornou uma sessão de terminal" }
        return ActivationResponse(
            terminalId = json.getString("terminalId"),
            companyId = json.getString("companyId"),
            companyName = json.optString("companyName", "Estabelecimento"),
            sessionToken = sessionToken
        )
    }

    private fun parseTerminalConfiguration(raw: String): TerminalConfiguration {
        val json = JSONObject(raw)
        return TerminalConfiguration(
            companyName = json.optString("companyName", "Estabelecimento"),
            tablesCount = json.optJSONArray("tables")?.length() ?: 0,
            commandsCount = json.optJSONArray("commands")?.length() ?: 0
        )
    }

    private fun saveActivation(activation: ActivationResponse) {
        getSharedPreferences("terminal_session", MODE_PRIVATE).edit()
            .putString("terminal_id", activation.terminalId)
            .putString("company_id", activation.companyId)
            .putString("company_name", activation.companyName)
            .putString("terminal_session_token", activation.sessionToken)
            .commit()
    }

    private fun saveConfiguration(config: TerminalConfiguration) {
        getSharedPreferences("terminal_config", MODE_PRIVATE).edit()
            .putString("company_name", config.companyName)
            .putInt("tables_count", config.tablesCount)
            .putInt("commands_count", config.commandsCount)
            .commit()
    }

    private fun clearActivation() {
        getSharedPreferences("terminal_session", MODE_PRIVATE).edit().clear().commit()
        getSharedPreferences("terminal_config", MODE_PRIVATE).edit().clear().commit()
    }

    private fun getOrCreateDeviceId(): String {
        val preferences = getSharedPreferences("terminal_identity", MODE_PRIVATE)
        preferences.getString("device_id", null)?.let { return it }
        val created = UUID.randomUUID().toString()
        preferences.edit().putString("device_id", created).apply()
        return created
    }

    private fun readTerminalSerial(): String = android.os.Build.SERIAL ?: "UNKNOWN"

    private fun setBusy(busy: Boolean, message: String) {
        scanButton.isEnabled = !busy
        showStatus(message)
    }

    private fun showStatus(message: String) {
        statusText.text = message
        Log.i(TAG, message)
    }

    private fun toast(message: String) {
        runOnUiThread {
            notificationText.text = message
            notificationText.visibility = View.VISIBLE
        }
    }

    private fun hideKeyboard() {
        val manager = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        manager.hideSoftInputFromWindow(pinInput.windowToken, 0)
    }
}

private class TableCardLayout(context: Context) : LinearLayout(context) {
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        val width = measuredWidth
        if (width > 0) {
            // Mantém a proporção compacta anterior, independentemente do conteúdo.
            setMeasuredDimension(width, (width * 1.04f).toInt())
        }
    }
}

data class ActivationResponse(
    val terminalId: String,
    val companyId: String,
    val companyName: String,
    val sessionToken: String
)

data class TerminalConfiguration(
    val companyName: String,
    val tablesCount: Int,
    val commandsCount: Int
)
