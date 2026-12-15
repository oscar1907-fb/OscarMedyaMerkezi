package com.arac.medyamerkezi

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.ContentUris
import android.content.Context
import android.content.SharedPreferences
import android.content.res.Configuration
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.DragEvent
import android.view.GestureDetector
import android.view.Gravity
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.GridView
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.bumptech.glide.Glide
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Collections
import java.util.Date
import java.util.Locale

@OptIn(UnstableApi::class)
class KokpitController(private val context: Context, private val rootView: View) {

    data class PlaylistItem(val name: String, val url: String)
    data class MediaFileItem(val title: String, val uri: Uri, val type: String)
    data class AppTile(val id: String, val title: String, val url: String = "", val supportsCredentials: Boolean = false)

    private val isPhoneDevice: Boolean = context is PhoneMainActivity
    private val licenseManager = LicenseManager(context)
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val mainHandler = Handler(Looper.getMainLooper())
    private var carMediaSession: CarMediaSessionHelper? = null

    // Kök & Ana Ekran
    private val rootKokpitFrame = rootView.findViewById(R.id.rootKokpitFrame) as FrameLayout
    private val panelHomeGrid = rootView.findViewById(R.id.panelHomeGrid) as LinearLayout
    private val homeTopBar = rootView.findViewById(R.id.homeTopBar) as LinearLayout
    private val txtHomeClock = rootView.findViewById(R.id.txtHomeClock) as TextView
    private val txtHomeTitle = rootView.findViewById(R.id.txtHomeTitle) as TextView
    private val txtHomeLicenseBadge = rootView.findViewById(R.id.txtHomeLicenseBadge) as TextView
    private val btnOrientHome = rootView.findViewById(R.id.btnOrientHome) as Button
    private val btnThemeHome = rootView.findViewById(R.id.btnThemeHome) as Button
    private val btnToggleEditOrder = rootView.findViewById(R.id.btnToggleEditOrder) as Button
    private val txtEditHint = rootView.findViewById(R.id.txtEditHint) as TextView
    private val homeGridContainer = rootView.findViewById(R.id.homeGridContainer) as LinearLayout

    // Çalışma Alanı & Üst Bar
    private val panelWorkspace = rootView.findViewById(R.id.panelWorkspace) as LinearLayout
    private val workspaceTopBar = rootView.findViewById(R.id.workspaceTopBar) as LinearLayout
    private val topBarDivider = rootView.findViewById(R.id.topBarDivider) as View
    private val btnGlobalBack = rootView.findViewById(R.id.btnGlobalBack) as Button
    private val btnGlobalHome = rootView.findViewById(R.id.btnGlobalHome) as Button
    private val txtWorkspaceTitle = rootView.findViewById(R.id.txtWorkspaceTitle) as TextView
    private val btnWebCredentials = rootView.findViewById(R.id.btnWebCredentials) as Button
    private val btnGlobalKeyboard = rootView.findViewById(R.id.btnGlobalKeyboard) as Button

    // Sol Dinamik Menü
    private val sidebarContainer = rootView.findViewById(R.id.sidebarContainer) as LinearLayout
    private val sidebarDivider = rootView.findViewById(R.id.sidebarDivider) as View
    private val txtClock = rootView.findViewById(R.id.txtClock) as TextView
    private val sidebarButtonsContainer = rootView.findViewById(R.id.sidebarButtonsContainer) as LinearLayout
    private val sidebarButtonMap = LinkedHashMap<String, Button>()

    // Alt Paneller
    private val panelTv = rootView.findViewById(R.id.panelTv) as LinearLayout
    private val panelFilms = rootView.findViewById(R.id.panelFilms) as FrameLayout
    private val panelRadio = rootView.findViewById(R.id.panelRadio) as LinearLayout
    private val panelGallery = rootView.findViewById(R.id.panelGallery) as LinearLayout
    private val panelMirror = rootView.findViewById(R.id.panelMirror) as LinearLayout
    private val panelWeb = rootView.findViewById(R.id.panelWeb) as LinearLayout
    private val panelSettings = rootView.findViewById(R.id.panelSettings) as LinearLayout

    // Pro TV Bileşenleri
    private val tvPlayerColumn = rootView.findViewById(R.id.tvPlayerColumn) as LinearLayout
    private val tvTopBar = rootView.findViewById(R.id.tvTopBar) as LinearLayout
    private val txtNowPlaying = rootView.findViewById(R.id.txtNowPlaying) as TextView
    private val btnFavCurrent = rootView.findViewById(R.id.btnFavCurrent) as Button
    private val btnQualityMode = rootView.findViewById(R.id.btnQualityMode) as Button
    private val btnResizeMode = rootView.findViewById(R.id.btnResizeMode) as Button
    private val btnToggleChannelList = rootView.findViewById(R.id.btnToggleChannelList) as Button
    private val btnQuickAddIptv = rootView.findViewById(R.id.btnQuickAddIptv) as Button
    private val playerView = rootView.findViewById(R.id.playerView) as PlayerView
    private val tvZappingOverlay = rootView.findViewById(R.id.tvZappingOverlay) as LinearLayout
    private val txtZappingChannel = rootView.findViewById(R.id.txtZappingChannel) as TextView
    private val btnExitFullscreen = rootView.findViewById(R.id.btnExitFullscreen) as Button
    private val tvFullscreenHud = rootView.findViewById(R.id.tvFullscreenHud) as LinearLayout
    private val txtHudTitle = rootView.findViewById(R.id.txtHudTitle) as TextView
    private val txtHudMeta = rootView.findViewById(R.id.txtHudMeta) as TextView
    private val btnHudMute = rootView.findViewById(R.id.btnHudMute) as Button
    private val btnHudVolDown = rootView.findViewById(R.id.btnHudVolDown) as Button
    private val txtHudVolPercent = rootView.findViewById(R.id.txtHudVolPercent) as TextView
    private val btnHudVolUp = rootView.findViewById(R.id.btnHudVolUp) as Button
    private val btnHudPrev = rootView.findViewById(R.id.btnHudPrev) as Button
    private val btnHudBackCh = rootView.findViewById(R.id.btnHudBackCh) as Button
    private val btnHudFav = rootView.findViewById(R.id.btnHudFav) as Button
    private val btnHudNext = rootView.findViewById(R.id.btnHudNext) as Button
    private val playerBottomBar = rootView.findViewById(R.id.playerBottomBar) as LinearLayout
    private val btnPrevChannel = rootView.findViewById(R.id.btnPrevChannel) as Button
    private val btnPlayPauseTv = rootView.findViewById(R.id.btnPlayPauseTv) as Button
    private val btnNextChannel = rootView.findViewById(R.id.btnNextChannel) as Button
    private val btnTvMute = rootView.findViewById(R.id.btnTvMute) as Button
    private val btnTvVolDown = rootView.findViewById(R.id.btnTvVolDown) as Button
    private val seekTvVolume = rootView.findViewById(R.id.seekTvVolume) as SeekBar
    private val btnTvVolUp = rootView.findViewById(R.id.btnTvVolUp) as Button
    private val txtTvVolPercent = rootView.findViewById(R.id.txtTvVolPercent) as TextView
    private val btnFullscreen = rootView.findViewById(R.id.btnFullscreen) as Button
    private val channelListPanel = rootView.findViewById(R.id.channelListPanel) as LinearLayout
    private val editChannelSearch = rootView.findViewById(R.id.editChannelSearch) as EditText
    private val btnSearchKb = rootView.findViewById(R.id.btnSearchKb) as Button
    private val playlistScroll = rootView.findViewById(R.id.playlistScroll) as HorizontalScrollView
    private val playlistChipsContainer = rootView.findViewById(R.id.playlistChipsContainer) as LinearLayout
    private val btnCategoryFilter = rootView.findViewById(R.id.btnCategoryFilter) as Button
    private val listIptvChannels = rootView.findViewById(R.id.listIptvChannels) as ListView

    // Sinema / Filmler Bileşenleri
    private val filmBrowserLayout = rootView.findViewById(R.id.filmBrowserLayout) as LinearLayout
    private val editFilmSearch = rootView.findViewById(R.id.editFilmSearch) as EditText
    private val btnFilmSearchKb = rootView.findViewById(R.id.btnFilmSearchKb) as Button
    private val btnFilmCategory = rootView.findViewById(R.id.btnFilmCategory) as Button
    private val btnFilmRefresh = rootView.findViewById(R.id.btnFilmRefresh) as Button
    private val txtFilmStatus = rootView.findViewById(R.id.txtFilmStatus) as TextView
    private val gridFilms = rootView.findViewById(R.id.gridFilms) as GridView
    private val filmPlayerContainer = rootView.findViewById(R.id.filmPlayerContainer) as FrameLayout
    private val filmPlayerView = rootView.findViewById(R.id.filmPlayerView) as PlayerView
    private val txtFilmPlayingTitle = rootView.findViewById(R.id.txtFilmPlayingTitle) as TextView
    private val btnFilmMute = rootView.findViewById(R.id.btnFilmMute) as Button
    private val btnFilmVolDown = rootView.findViewById(R.id.btnFilmVolDown) as Button
    private val txtFilmVolPercent = rootView.findViewById(R.id.txtFilmVolPercent) as TextView
    private val btnFilmVolUp = rootView.findViewById(R.id.btnFilmVolUp) as Button
    private val btnCloseFilmPlayer = rootView.findViewById(R.id.btnCloseFilmPlayer) as Button

    // Radyo Bileşenleri
    private val radioNowCard = rootView.findViewById(R.id.radioNowCard) as LinearLayout
    private val txtRadioNowName = rootView.findViewById(R.id.txtRadioNowName) as TextView
    private val txtRadioNowGroup = rootView.findViewById(R.id.txtRadioNowGroup) as TextView
    private val txtRadioStatus = rootView.findViewById(R.id.txtRadioStatus) as TextView
    private val btnRadioPrev = rootView.findViewById(R.id.btnRadioPrev) as Button
    private val btnRadioPlayPause = rootView.findViewById(R.id.btnRadioPlayPause) as Button
    private val btnRadioNext = rootView.findViewById(R.id.btnRadioNext) as Button
    private val btnRadioFav = rootView.findViewById(R.id.btnRadioFav) as Button
    private val btnRadioMute = rootView.findViewById(R.id.btnRadioMute) as Button
    private val btnRadioVolDown = rootView.findViewById(R.id.btnRadioVolDown) as Button
    private val seekRadioVolume = rootView.findViewById(R.id.seekRadioVolume) as SeekBar
    private val btnRadioVolUp = rootView.findViewById(R.id.btnRadioVolUp) as Button
    private val txtRadioVolPercent = rootView.findViewById(R.id.txtRadioVolPercent) as TextView
    private val editRadioSearch = rootView.findViewById(R.id.editRadioSearch) as EditText
    private val btnRadioSearchKb = rootView.findViewById(R.id.btnRadioSearchKb) as Button
    private val btnRadioCategory = rootView.findViewById(R.id.btnRadioCategory) as Button
    private val listRadioStations = rootView.findViewById(R.id.listRadioStations) as ListView

    // Galeri Bileşenleri
    private val btnGalVideos = rootView.findViewById(R.id.btnGalVideos) as Button
    private val btnGalAudio = rootView.findViewById(R.id.btnGalAudio) as Button
    private val btnGalImages = rootView.findViewById(R.id.btnGalImages) as Button
    private val btnGalRefresh = rootView.findViewById(R.id.btnGalRefresh) as Button
    private val listGalleryItems = rootView.findViewById(R.id.listGalleryItems) as ListView
    private val galleryPlayerView = rootView.findViewById(R.id.galleryPlayerView) as PlayerView
    private val galleryImageView = rootView.findViewById(R.id.galleryImageView) as ImageView

    // Ekran Yansıtma Bileşenleri
    private val txtMirrorStatus = rootView.findViewById(R.id.txtMirrorStatus) as TextView
    private val btnStartMirror = rootView.findViewById(R.id.btnStartMirror) as Button
    private val btnStopMirror = rootView.findViewById(R.id.btnStopMirror) as Button
    private val mirrorSurfaceView = rootView.findViewById(R.id.mirrorSurfaceView) as SurfaceView
    private val mirrorPhoneInfoCard = rootView.findViewById(R.id.mirrorPhoneInfoCard) as LinearLayout
    private val txtMirrorPhoneMsg = rootView.findViewById(R.id.txtMirrorPhoneMsg) as TextView

    // Web & Alt Ses Barı
    private val browserBar = rootView.findViewById(R.id.browserBar) as LinearLayout
    private val btnWebBack = rootView.findViewById(R.id.btnWebBack) as Button
    private val btnWebReload = rootView.findViewById(R.id.btnWebReload) as Button
    private val editWebUrl = rootView.findViewById(R.id.editWebUrl) as EditText
    private val btnWebKb = rootView.findViewById(R.id.btnWebKb) as Button
    private val btnWebGo = rootView.findViewById(R.id.btnWebGo) as Button
    private val webView = rootView.findViewById(R.id.webView) as WebView
    private val webBottomMediaBar = rootView.findViewById(R.id.webBottomMediaBar) as LinearLayout
    private val btnWebMute = rootView.findViewById(R.id.btnWebMute) as Button
    private val btnWebVolDown = rootView.findViewById(R.id.btnWebVolDown) as Button
    private val seekWebVolume = rootView.findViewById(R.id.seekWebVolume) as SeekBar
    private val btnWebVolUp = rootView.findViewById(R.id.btnWebVolUp) as Button
    private val txtWebVolPercent = rootView.findViewById(R.id.txtWebVolPercent) as TextView
    private val fullscreenWebContainer = rootView.findViewById(R.id.fullscreenWebContainer) as FrameLayout

    // Ayarlar
    private val tabM3u = rootView.findViewById(R.id.tabM3u) as Button
    private val tabXtream = rootView.findViewById(R.id.tabXtream) as Button
    private val tabThemes = rootView.findViewById(R.id.tabThemes) as Button
    private val tabLicense = rootView.findViewById(R.id.tabLicense) as Button
    private val tabGeneral = rootView.findViewById(R.id.tabGeneral) as Button
    private val secM3u = rootView.findViewById(R.id.secM3u) as LinearLayout
    private val editM3uName = rootView.findViewById(R.id.editM3uName) as EditText
    private val editM3uUrl = rootView.findViewById(R.id.editM3uUrl) as EditText
    private val btnAddM3u = rootView.findViewById(R.id.btnAddM3u) as Button
    private val settingsPlaylistsContainer = rootView.findViewById(R.id.settingsPlaylistsContainer) as LinearLayout
    private val secXtream = rootView.findViewById(R.id.secXtream) as ScrollView
    private val secXtreamBox = rootView.findViewById(R.id.secXtreamBox) as LinearLayout
    private val editXtreamName = rootView.findViewById(R.id.editXtreamName) as EditText
    private val editXtreamServer = rootView.findViewById(R.id.editXtreamServer) as EditText
    private val editXtreamUser = rootView.findViewById(R.id.editXtreamUser) as EditText
    private val editXtreamPass = rootView.findViewById(R.id.editXtreamPass) as EditText
    private val btnAddXtream = rootView.findViewById(R.id.btnAddXtream) as Button
    private val secThemes = rootView.findViewById(R.id.secThemes) as ScrollView
    private val themeButtonsContainer = rootView.findViewById(R.id.themeButtonsContainer) as LinearLayout

    // Lisans & Yönetici
    private val secLicense = rootView.findViewById(R.id.secLicense) as ScrollView
    private val licStatusCard = rootView.findViewById(R.id.licStatusCard) as LinearLayout
    private val txtLicStatusTitle = rootView.findViewById(R.id.txtLicStatusTitle) as TextView
    private val txtLicDeviceId = rootView.findViewById(R.id.txtLicDeviceId) as TextView
    private val txtLicCountdown = rootView.findViewById(R.id.txtLicCountdown) as TextView
    private val editLicenseKey = rootView.findViewById(R.id.editLicenseKey) as EditText
    private val btnLicKb = rootView.findViewById(R.id.btnLicKb) as Button
    private val btnActivateLicense = rootView.findViewById(R.id.btnActivateLicense) as Button
    private val accountCard = rootView.findViewById(R.id.accountCard) as LinearLayout
    private val txtAccountEmail = rootView.findViewById(R.id.txtAccountEmail) as TextView
    private val btnLogoutAccount = rootView.findViewById(R.id.btnLogoutAccount) as Button
    private val adminPanelBox = rootView.findViewById(R.id.adminPanelBox) as LinearLayout
    private val txtAdminHeader = rootView.findViewById(R.id.txtAdminHeader) as TextView
    private val btnPlanUnl = rootView.findViewById(R.id.btnPlanUnl) as Button
    private val btnPlanYr = rootView.findViewById(R.id.btnPlanYr) as Button
    private val btnPlanMo = rootView.findViewById(R.id.btnPlanMo) as Button
    private val editAdminTargetEmail = rootView.findViewById(R.id.editAdminTargetEmail) as EditText
    private val editAdminNote = rootView.findViewById(R.id.editAdminNote) as EditText
    private val btnAdminGenerateKey = rootView.findViewById(R.id.btnAdminGenerateKey) as Button
    private val txtAdminListTitle = rootView.findViewById(R.id.txtAdminListTitle) as TextView
    private val btnPageSize20 = rootView.findViewById(R.id.btnPageSize20) as Button
    private val btnPageSize30 = rootView.findViewById(R.id.btnPageSize30) as Button
    private val btnPageSize50 = rootView.findViewById(R.id.btnPageSize50) as Button
    private val btnPageSize100 = rootView.findViewById(R.id.btnPageSize100) as Button
    private val btnAdminRefresh = rootView.findViewById(R.id.btnAdminRefresh) as Button
    private val btnFilterAll = rootView.findViewById(R.id.btnFilterAll) as Button
    private val btnFilterActive = rootView.findViewById(R.id.btnFilterActive) as Button
    private val btnFilterUnused = rootView.findViewById(R.id.btnFilterUnused) as Button
    private val btnFilterExpired = rootView.findViewById(R.id.btnFilterExpired) as Button
    private val btnFilterRevoked = rootView.findViewById(R.id.btnFilterRevoked) as Button
    private val btnFilterDeleted = rootView.findViewById(R.id.btnFilterDeleted) as Button
    private val editAdminSearch = rootView.findViewById(R.id.editAdminSearch) as EditText
    private val btnAdminSearchKb = rootView.findViewById(R.id.btnAdminSearchKb) as Button
    private val adminKeysContainer = rootView.findViewById(R.id.adminKeysContainer) as LinearLayout
    private val txtAdminRangeInfo = rootView.findViewById(R.id.txtAdminRangeInfo) as TextView
    private val btnAdminPrevPage = rootView.findViewById(R.id.btnAdminPrevPage) as Button
    private val txtAdminPageInfo = rootView.findViewById(R.id.txtAdminPageInfo) as TextView
    private val btnAdminNextPage = rootView.findViewById(R.id.btnAdminNextPage) as Button
    private val statCardTotal = rootView.findViewById(R.id.statCardTotal) as LinearLayout
    private val statCardActive = rootView.findViewById(R.id.statCardActive) as LinearLayout
    private val statCardUnused = rootView.findViewById(R.id.statCardUnused) as LinearLayout
    private val statCardExpired = rootView.findViewById(R.id.statCardExpired) as LinearLayout
    private val statCardRevoked = rootView.findViewById(R.id.statCardRevoked) as LinearLayout
    private val statCardDeleted = rootView.findViewById(R.id.statCardDeleted) as LinearLayout
    private val txtStatTotal = rootView.findViewById(R.id.txtStatTotal) as TextView
    private val txtStatActive = rootView.findViewById(R.id.txtStatActive) as TextView
    private val txtStatUnused = rootView.findViewById(R.id.txtStatUnused) as TextView
    private val txtStatExpired = rootView.findViewById(R.id.txtStatExpired) as TextView
    private val txtStatRevoked = rootView.findViewById(R.id.txtStatRevoked) as TextView
    private val txtStatDeleted = rootView.findViewById(R.id.txtStatDeleted) as TextView

    // Genel Ayarlar & Sürüm Güncelleme
    private val secGeneral = rootView.findViewById(R.id.secGeneral) as ScrollView
    private val secGeneralBox = rootView.findViewById(R.id.secGeneralBox) as LinearLayout
    private val updateCardBox = rootView.findViewById(R.id.updateCardBox) as LinearLayout
    private val txtUpdateVersionInfo = rootView.findViewById(R.id.txtUpdateVersionInfo) as TextView
    private val txtUpdateStatus = rootView.findViewById(R.id.txtUpdateStatus) as TextView
    private val btnCheckUpdate = rootView.findViewById(R.id.btnCheckUpdate) as Button
    private val txtOrientLabel = rootView.findViewById(R.id.txtOrientLabel) as TextView
    private val btnSetOrientAuto = rootView.findViewById(R.id.btnSetOrientAuto) as Button
    private val btnSetOrientLand = rootView.findViewById(R.id.btnSetOrientLand) as Button
    private val btnSetOrientPort = rootView.findViewById(R.id.btnSetOrientPort) as Button
    private val txtFilmM3uLabel = rootView.findViewById(R.id.txtFilmM3uLabel) as TextView
    private val editFilmM3uUrl = rootView.findViewById(R.id.editFilmM3uUrl) as EditText
    private val btnSaveFilmM3u = rootView.findViewById(R.id.btnSaveFilmM3u) as Button
    private val btnGoogleSignIn = rootView.findViewById(R.id.btnGoogleSignIn) as Button
    private val adminKokpitConfigBox = rootView.findViewById(R.id.adminKokpitConfigBox) as LinearLayout
    private val txtAppNameLabel = rootView.findViewById(R.id.txtAppNameLabel) as TextView
    private val editGlobalAppName = rootView.findViewById(R.id.editGlobalAppName) as EditText
    private val btnSaveGlobalAppName = rootView.findViewById(R.id.btnSaveGlobalAppName) as Button
    private val editRemoteSyncUrl = rootView.findViewById(R.id.editRemoteSyncUrl) as EditText
    private val btnSaveRemoteSyncUrl = rootView.findViewById(R.id.btnSaveRemoteSyncUrl) as Button
    private val txtKokpitLabel = rootView.findViewById(R.id.txtKokpitLabel) as TextView
    private val editKokpitUrl = rootView.findViewById(R.id.editKokpitUrl) as EditText
    private val btnSaveKokpit = rootView.findViewById(R.id.btnSaveKokpit) as Button
    private val btnResetDefaults = rootView.findViewById(R.id.btnResetDefaults) as Button

    // Gerçek Google Doğrulama & Kilit Ekranı
    private val panelAuthGate = rootView.findViewById(R.id.panelAuthGate) as LinearLayout
    private val authCardBox = rootView.findViewById(R.id.authCardBox) as LinearLayout
    private val txtGateTitle = rootView.findViewById(R.id.txtGateTitle) as TextView
    private val txtGateSubtitle = rootView.findViewById(R.id.txtGateSubtitle) as TextView
    private val btnGateReload = rootView.findViewById(R.id.btnGateReload) as Button
    private val btnGateWebKb = rootView.findViewById(R.id.btnGateWebKb) as Button
    private val gateLoginSection = rootView.findViewById(R.id.gateLoginSection) as LinearLayout
    private val gateAuthWebView = rootView.findViewById(R.id.gateAuthWebView) as WebView
    private val gateLockSection = rootView.findViewById(R.id.gateLockSection) as LinearLayout
    private val txtGateDeviceId = rootView.findViewById(R.id.txtGateDeviceId) as TextView
    private val editGateLicKey = rootView.findViewById(R.id.editGateLicKey) as EditText
    private val btnGateLicKb = rootView.findViewById(R.id.btnGateLicKb) as Button
    private val btnGateActivate = rootView.findViewById(R.id.btnGateActivate) as Button
    private val btnGateSwitchEmail = rootView.findViewById(R.id.btnGateSwitchEmail) as Button

    // Klavye
    private val keyboardContainer = rootView.findViewById(R.id.keyboardContainer) as FrameLayout
    private lateinit var carKeyboard: CarKeyboardView

    // Pro Oynatıcılar & Durum
    private val tvHttpFactory: DefaultHttpDataSource.Factory = ProStreamEngine.createHttpFactory()
    private val filmHttpFactory: DefaultHttpDataSource.Factory = ProStreamEngine.createHttpFactory()
    private val radioHttpFactory: DefaultHttpDataSource.Factory = ProStreamEngine.createHttpFactory()
    private var exoPlayer: ExoPlayer? = null
    private var filmPlayer: ExoPlayer? = null
    private var radioPlayer: ExoPlayer? = null
    private var galleryPlayer: ExoPlayer? = null
    private var customWebView: View? = null
    private var customWebCallback: WebChromeClient.CustomViewCallback? = null
    private var channelAdapter: ArrayAdapter<ProStreamEngine.StreamItem>? = null
    private var filmAdapter: ArrayAdapter<ProStreamEngine.StreamItem>? = null
    private var radioAdapter: ArrayAdapter<ProStreamEngine.StreamItem>? = null

    private val playlists = mutableListOf<PlaylistItem>()
    private val favoriteChannels = mutableListOf<ProStreamEngine.StreamItem>()
    private val allChannels = mutableListOf<ProStreamEngine.StreamItem>()
    private val filteredChannels = mutableListOf<ProStreamEngine.StreamItem>()

    private val allFilms = mutableListOf<ProStreamEngine.StreamItem>()
    private val filteredFilms = mutableListOf<ProStreamEngine.StreamItem>()
    private var selectedFilmCategory = "ALL"
    private var currentFilmItem: ProStreamEngine.StreamItem? = null
    private var filmTriedHls = false

    private val allRadios = mutableListOf<ProStreamEngine.StreamItem>()
    private val filteredRadios = mutableListOf<ProStreamEngine.StreamItem>()
    private val favoriteRadioUrls = LinkedHashSet<String>()
    private var selectedRadioCategory = "ALL"
    private var currentRadioItem: ProStreamEngine.StreamItem? = null
    private var currentRadioIndex = -1

    private val galleryFiles = mutableListOf<MediaFileItem>()
    private val appTiles = mutableListOf<AppTile>()
    private val navHistory = mutableListOf<String>()

    private val allAppDefinitions: Map<String, AppTile> = linkedMapOf(
        "youtube" to AppTile("youtube", "YouTube", "https://m.youtube.com", false),
        "ytkids" to AppTile("ytkids", "YouTube Kids", "https://www.youtubekids.com", false),
        "tv" to AppTile("tv", "Canlı TV"),
        "films" to AppTile("films", "Filmler"),
        "radio" to AppTile("radio", "Radyo"),
        "netflix" to AppTile("netflix", "Netflix", "https://www.netflix.com/tr/login", true),
        "bein" to AppTile("bein", "beIN CONNECT", "https://www.beinconnect.com.tr", true),
        "tod" to AppTile("tod", "TOD", "https://www.todtv.com.tr", true),
        "disney" to AppTile("disney", "Disney+", "https://www.disneyplus.com/tr-tr/login", true),
        "prime" to AppTile("prime", "Prime Video", "https://www.primevideo.com", true),
        "blutv" to AppTile("blutv", "BluTV", "https://www.blutv.com/giris", true),
        "exxen" to AppTile("exxen", "Exxen", "https://www.exxen.com/tr/sign-in", true),
        "puhutv" to AppTile("puhutv", "puhutv", "https://puhutv.com", true),
        "gain" to AppTile("gain", "GAİN", "https://www.gain.tv", true),
        "mubi" to AppTile("mubi", "MUBI", "https://mubi.com/tr/login", true),
        "facebook" to AppTile("facebook", "Facebook", "https://m.facebook.com", true),
        "instagram" to AppTile("instagram", "Instagram", "https://www.instagram.com/accounts/login/", true),
        "tiktok" to AppTile("tiktok", "TikTok", "https://www.tiktok.com/login", true),
        "mackolik" to AppTile("mackolik", "Maçkolik", "https://www.mackolik.com", true),
        "chrome" to AppTile("chrome", "Google Chrome", "https://www.google.com", false),
        "gallery" to AppTile("gallery", "Galeri"),
        "mirror" to AppTile("mirror", "Ekran Yansıtma"),
        "kokpit" to AppTile("kokpit", "Özel Kokpit"),
        "settings" to AppTile("settings", "Ayarlar"),
        "exit" to AppTile("exit", "Çıkış")
    )

    private var currentAppId = "home"
    private var currentThemeId = "tvbox_dark"
    private var currentOrientMode = "auto"
    private var currentPlayingChannel: ProStreamEngine.StreamItem? = null
    private var prevPlayingChannel: ProStreamEngine.StreamItem? = null
    private var currentChannelIndex = -1
    private var currentPlaylistIndex = -2
    private var selectedCategory = "ALL"
    private var selectedMaxQuality = 0
    private var liveResolutionText = ""
    private var triedHls = false
    private var triedFallbackUa = false
    private var usingHls = false
    private var typeSaved = false
    private var isChannelListVisible = true
    private var currentGalleryType = "video"
    private var currentSettingsTab = 0
    private var selectedAdminPlan = "UNL1"
    private var isFullscreen = false
    private var isMuted = false
    private var lastNonZeroVolStep = 8
    private var resizeModeState = 0
    private var isEditOrderMode = false
    private var selectedSwapIndex = -1
    private var activeWebAppKey = ""
    private var authVerifiedLock = false

    private var adminFilterStatus = "ALL"
    private var adminPageSize = 20
    private var adminCurrentPage = 1
    private var adminSearchQuery = ""

    private val qualityOptions = intArrayOf(0, 1080, 720, 480)
    private val hideHudRunnable = Runnable { tvFullscreenHud.visibility = View.GONE }
    private val restoreQualityRunnable = Runnable {
        exoPlayer?.let { ProStreamEngine.applyQuality(it, selectedMaxQuality, forceLowestForFastStart = false) }
    }

    private val tickerRunnable = object : Runnable {
        override fun run() {
            val timeStr = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
            txtClock.text = timeStr
            txtHomeClock.text = timeStr
            updateLicenseIndicators()
            mainHandler.postDelayed(this, 1000)
        }
    }

    private fun currentPack(): ThemeEngine.ThemePack = ThemeEngine.byId(currentThemeId)

    private fun getGlobalPrefs(): SharedPreferences =
        context.getSharedPreferences("AracMedya_SecureGlobal", Context.MODE_PRIVATE)

    private fun getProfilePrefs(): SharedPreferences {
        val mail = licenseManager.getLoggedInEmail() ?: "varsayilan"
        val safeKey = mail.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]"), "_")
        return context.getSharedPreferences("AracMedya_Profil_$safeKey", Context.MODE_PRIVATE)
    }

    fun setup() {
        carKeyboard = CarKeyboardView(context)
        keyboardContainer.removeAllViews()
        keyboardContainer.addView(carKeyboard)

        playerView.useController = false
        filmPlayerView.useController = true
        allRadios.clear()
        allRadios.addAll(RadioCatalog.defaultStations())

        setupCarMediaSession()
        setupTvGestures()
        setupGateAuthWebView()
        setupWebView()
        setupVolumeControls()
        setupListeners()
        setupMirrorSurface()

        loadProfileState()
        applyTheme()
        refreshVersionUi()
        mainHandler.post(tickerRunnable)
        checkAuthAndStart()

        licenseManager.syncRemoteAppName { _ ->
            mainHandler.post {
                refreshAppNameUi()
                updateLicenseIndicators()
            }
        }

        mainHandler.postDelayed({
            UpdateManager.checkForUpdate(
                context = context,
                manualCheck = false,
                isPhoneDevice = isPhoneDevice
            ) { statusText ->
                txtUpdateStatus.text = statusText
            }
        }, 2500)
    }

    // =========================================================
    // DİREKSİYON MEDYA TUŞLARI (MEDIA SESSION + DONANIM TUŞLARI)
    // =========================================================
    private fun setupCarMediaSession() {
        carMediaSession = CarMediaSessionHelper(
            context = context,
            onNext = { handleHardwareMediaNext() },
            onPrev = { handleHardwareMediaPrev() },
            onPlay = { handleHardwareMediaPlay() },
            onPause = { handleHardwareMediaPause() },
            onTogglePlayPause = { handleHardwareMediaToggle() }
        )
        rootKokpitFrame.isFocusableInTouchMode = true
        rootKokpitFrame.setOnKeyListener { _, _, event ->
            if (event != null) carMediaSession?.handleKeyEvent(event) == true else false
        }
    }

    fun dispatchHardwareKeyEvent(event: KeyEvent): Boolean {
        return carMediaSession?.handleKeyEvent(event) == true
    }

    private fun handleHardwareMediaNext() {
        when {
            panelTv.visibility == View.VISIBLE -> zapChannel(1)
            panelRadio.visibility == View.VISIBLE -> zapRadio(1)
            panelFilms.visibility == View.VISIBLE && filmPlayerContainer.visibility == View.VISIBLE -> {
                filmPlayer?.let { p ->
                    val target = (p.currentPosition + 15_000L).coerceAtMost(p.duration.coerceAtLeast(0L))
                    p.seekTo(target)
                }
            }
        }
    }

    private fun handleHardwareMediaPrev() {
        when {
            panelTv.visibility == View.VISIBLE -> zapChannel(-1)
            panelRadio.visibility == View.VISIBLE -> zapRadio(-1)
            panelFilms.visibility == View.VISIBLE && filmPlayerContainer.visibility == View.VISIBLE -> {
                filmPlayer?.let { p -> p.seekTo((p.currentPosition - 15_000L).coerceAtLeast(0L)) }
            }
        }
    }

    private fun handleHardwareMediaPlay() {
        when {
            panelTv.visibility == View.VISIBLE -> {
                exoPlayer?.play(); btnPlayPauseTv.text = "⏸"
                currentPlayingChannel?.let { carMediaSession?.updatePlayback(true, it.name, "Canlı TV • ${it.group}") }
            }
            panelRadio.visibility == View.VISIBLE -> {
                radioPlayer?.play(); btnRadioPlayPause.text = "⏸"; txtRadioStatus.text = "🔴 Canlı Yayında"
                currentRadioItem?.let { carMediaSession?.updatePlayback(true, it.name, "Radyo • ${it.group}") }
            }
            panelFilms.visibility == View.VISIBLE && filmPlayerContainer.visibility == View.VISIBLE -> {
                filmPlayer?.play()
                currentFilmItem?.let { carMediaSession?.updatePlayback(true, it.name, "Sinema • ${it.group}") }
            }
        }
    }

    private fun handleHardwareMediaPause() {
        when {
            panelTv.visibility == View.VISIBLE -> {
                exoPlayer?.pause(); btnPlayPauseTv.text = "▶"
                currentPlayingChannel?.let { carMediaSession?.updatePlayback(false, it.name, "Canlı TV • Duraklatıldı") }
            }
            panelRadio.visibility == View.VISIBLE -> {
                radioPlayer?.pause(); btnRadioPlayPause.text = "▶"; txtRadioStatus.text = "⏸ Duraklatıldı"
                currentRadioItem?.let { carMediaSession?.updatePlayback(false, it.name, "Radyo • Duraklatıldı") }
            }
            panelFilms.visibility == View.VISIBLE && filmPlayerContainer.visibility == View.VISIBLE -> {
                filmPlayer?.pause()
                currentFilmItem?.let { carMediaSession?.updatePlayback(false, it.name, "Sinema • Duraklatıldı") }
            }
        }
    }

    private fun handleHardwareMediaToggle() {
        when {
            panelTv.visibility == View.VISIBLE -> {
                if (exoPlayer?.isPlaying == true) handleHardwareMediaPause() else handleHardwareMediaPlay()
            }
            panelRadio.visibility == View.VISIBLE -> {
                if (radioPlayer?.isPlaying == true) handleHardwareMediaPause() else handleHardwareMediaPlay()
            }
            panelFilms.visibility == View.VISIBLE && filmPlayerContainer.visibility == View.VISIBLE -> {
                if (filmPlayer?.isPlaying == true) handleHardwareMediaPause() else handleHardwareMediaPlay()
            }
        }
    }

    private fun refreshVersionUi() {
        val vName = UpdateManager.getCurrentVersionName(context)
        val vCode = UpdateManager.getCurrentVersionCode(context)
        txtUpdateVersionInfo.text = "🚀 Mevcut Sürüm: v$vName (Yapı #$vCode)"
    }

    private fun setupTvGestures() {
        val gesture = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent): Boolean = true
            override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                if (!isFullscreen) {
                    toggleTvFullscreen(true)
                } else {
                    if (tvFullscreenHud.visibility == View.VISIBLE) hideFullscreenHud() else showFullscreenHud()
                }
                return true
            }
            override fun onFling(e1: MotionEvent?, e2: MotionEvent, velocityX: Float, velocityY: Float): Boolean {
                if (isFullscreen && Math.abs(velocityY) > Math.abs(velocityX) && Math.abs(velocityY) > 250f) {
                    zapChannel(if (velocityY < 0) 1 else -1)
                    return true
                }
                return false
            }
        })
        playerView.setOnTouchListener { _, ev -> gesture.onTouchEvent(ev) }
    }

    private fun refreshAppNameUi() {
        val appName = licenseManager.getAppName()
        val mail = licenseManager.getLoggedInEmail() ?: ""
        txtHomeTitle.text = if (mail.isNotEmpty()) "$appName • $mail" else appName
        if (panelAuthGate.visibility == View.VISIBLE && gateLoginSection.visibility == View.VISIBLE) {
            txtGateTitle.text = "🚗 $appName — Google Doğrulama"
        }
    }

    // =========================================================
    // GERÇEK GOOGLE ŞİFRE DOĞRULAMALI GİRİŞ
    // =========================================================
    private fun setupGateAuthWebView() {
        gateAuthWebView.settings.javaScriptEnabled = true
        gateAuthWebView.settings.domStorageEnabled = true
        gateAuthWebView.settings.databaseEnabled = true
        gateAuthWebView.settings.userAgentString = gateAuthWebView.settings.userAgentString
            .replace("; wv", "")
            .replace("Version/4.0 ", "")

        val cm = CookieManager.getInstance()
        cm.setAcceptCookie(true)
        cm.setAcceptThirdPartyCookies(gateAuthWebView, true)

        gateAuthWebView.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                val u = url ?: return
                if (u.startsWith("https://myaccount.google.com")) {
                    extractVerifiedGoogleEmail(attempt = 1)
                }
            }
        }
        gateAuthWebView.webChromeClient = WebChromeClient()
    }

    private fun extractVerifiedGoogleEmail(attempt: Int) {
        if (authVerifiedLock || panelAuthGate.visibility != View.VISIBLE) return
        val js = """
            (function() {
                var emailEl = document.querySelector('[data-email]');
                if (emailEl && emailEl.getAttribute('data-email')) return emailEl.getAttribute('data-email');
                var text = document.body ? document.body.innerText : '';
                var m = text.match(/[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\.[a-zA-Z]{2,}/);
                return m ? m[0] : '';
            })();
        """.trimIndent()
        gateAuthWebView.evaluateJavascript(js) { raw ->
            val cleaned = raw?.trim()?.removeSurrounding("\"")?.trim() ?: ""
            if (cleaned.contains("@") && cleaned.contains(".") && !cleaned.contains("example")) {
                authVerifiedLock = true
                CookieManager.getInstance().flush()
                licenseManager.setLoggedInEmail(cleaned)
                getGlobalPrefs().edit().putString("last_webview_email", cleaned).apply()
                carKeyboard.hide()
                Toast.makeText(context, "✅ Doğrulandı: $cleaned (YouTube & Chrome hazır)", Toast.LENGTH_LONG).show()
                checkAuthAndStart()
            } else if (attempt < 5) {
                mainHandler.postDelayed({ extractVerifiedGoogleEmail(attempt + 1) }, 1000)
            }
        }
    }

    private fun wipeWebViewSessionCompletely() {
        try {
            webView.stopLoading(); webView.loadUrl("about:blank")
            webView.clearCache(true); webView.clearHistory(); webView.clearFormData()
            gateAuthWebView.stopLoading(); gateAuthWebView.loadUrl("about:blank")
            gateAuthWebView.clearCache(true); gateAuthWebView.clearHistory(); gateAuthWebView.clearFormData()
            WebStorage.getInstance().deleteAllData()
            val cm = CookieManager.getInstance()
            cm.removeAllCookies(null)
            cm.flush()
        } catch (_: Exception) {}
    }

    private fun performFullLogout() {
        stopAllBackgroundMedia()
        wipeWebViewSessionCompletely()
        licenseManager.logout()
        getGlobalPrefs().edit().remove("last_webview_email").apply()
        allChannels.clear(); filteredChannels.clear(); currentPlayingChannel = null
        allFilms.clear(); filteredFilms.clear()
        authVerifiedLock = false
        showAuthGate(isLockMode = false)
        Toast.makeText(context, "Tüm Google ve platform oturumlarından çıkış yapıldı.", Toast.LENGTH_SHORT).show()
    }

    private fun checkAuthAndStart() {
        val email = licenseManager.getLoggedInEmail()
        if (email == null) {
            showAuthGate(isLockMode = false)
            return
        }
        val status = licenseManager.checkAccess(email)
        if (!status.isAllowed) {
            showAuthGate(isLockMode = true)
            return
        }
        panelAuthGate.visibility = View.GONE
        carKeyboard.hide()
        allChannels.clear(); filteredChannels.clear(); currentPlayingChannel = null
        allFilms.clear(); filteredFilms.clear()
        loadProfileState()
        applyTheme()
        showHomeGrid()
    }

    private fun showAuthGate(isLockMode: Boolean) {
        stopAllBackgroundMedia()
        panelHomeGrid.visibility = View.GONE
        panelWorkspace.visibility = View.GONE
        panelAuthGate.visibility = View.VISIBLE
        if (isLockMode) {
            val mail = licenseManager.getLoggedInEmail() ?: ""
            txtGateTitle.text = "🔒 Lisans / Deneme Süresi Doldu"
            txtGateSubtitle.text = "$mail hesabı için aktif lisans bulunamadı veya iptal edildi. Geçerli bir lisans anahtarı girin."
            txtGateDeviceId.text = "Cihaz Kimliği: ${licenseManager.getDeviceId()}"
            gateLoginSection.visibility = View.GONE
            gateLockSection.visibility = View.VISIBLE
            btnGateReload.visibility = View.GONE
            btnGateWebKb.visibility = View.GONE
        } else {
            authVerifiedLock = false
            txtGateTitle.text = "🚗 ${licenseManager.getAppName()} — Google Doğrulama"
            txtGateSubtitle.text = "Güvenli giriş için Google hesabınızla oturum açın. YouTube ve Chrome otomatik bağlanır."
            gateLoginSection.visibility = View.VISIBLE
            gateLockSection.visibility = View.GONE
            btnGateReload.visibility = View.VISIBLE
            btnGateWebKb.visibility = View.VISIBLE
            gateAuthWebView.loadUrl("https://accounts.google.com/ServiceLogin?continue=https%3A%2F%2Fmyaccount.google.com%2Femail")
        }
    }

    private fun updateLicenseIndicators() {
        val mail = licenseManager.getLoggedInEmail() ?: return
        val status = licenseManager.checkAccess(mail)
        if (!status.isAllowed && panelAuthGate.visibility != View.VISIBLE) {
            showAuthGate(isLockMode = true)
            return
        }
        txtHomeLicenseBadge.text = when {
            status.isAdmin -> "🛡 Yönetici"
            status.isLicensed && status.isUnlimited -> "✓ Sınırsız"
            status.isLicensed -> "⏳ ${licenseManager.formatLicenseCountdown(status.remainingLicenseMs)}"
            else -> "⏳ ${licenseManager.formatCountdown(status.remainingTrialMs)}"
        }
        if (panelSettings.visibility == View.VISIBLE && secLicense.visibility == View.VISIBLE) {
            txtLicStatusTitle.text = status.planLabel
            txtLicDeviceId.text = "Cihaz Kimliği: ${status.deviceId}"
            txtLicCountdown.text = when {
                status.isAdmin -> "YÖNETİCİ"
                status.isLicensed && status.isUnlimited -> "SINIRSIZ AKTİF"
                status.isLicensed -> licenseManager.formatLicenseCountdown(status.remainingLicenseMs)
                else -> licenseManager.formatCountdown(status.remainingTrialMs)
            }
        }
    }

    // =========================================================
    // WEBVIEW, YOUTUBE TAM EKRAN & KİŞİSEL BENİ HATIRLA KASASI
    // =========================================================
    private fun setupWebView() {
        webView.settings.javaScriptEnabled = true
        webView.settings.domStorageEnabled = true
        webView.settings.databaseEnabled = true
        webView.settings.mediaPlaybackRequiresUserGesture = false
        webView.settings.useWideViewPort = true
        webView.settings.loadWithOverviewMode = true
        webView.settings.userAgentString = webView.settings.userAgentString
            .replace("; wv", "")
            .replace("Version/4.0 ", "")

        val cm = CookieManager.getInstance()
        cm.setAcceptCookie(true)
        cm.setAcceptThirdPartyCookies(webView, true)

        webView.webViewClient = object : WebViewClient() {
            private fun isAllowedWebUrl(u: String?): Boolean {
                val l = u?.lowercase(Locale.ROOT) ?: return false
                return l.startsWith("http://") || l.startsWith("https://") ||
                    l.startsWith("about:") || l.startsWith("data:") ||
                    l.startsWith("blob:") || l.startsWith("javascript:")
            }

            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                return !isAllowedWebUrl(request?.url?.toString())
            }

            @Deprecated("Deprecated in Java")
            override fun shouldOverrideUrlLoading(view: WebView?, url: String?): Boolean {
                return !isAllowedWebUrl(url)
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                if (activeWebAppKey.isNotEmpty()) {
                    tryAutoFillSavedCredentials(activeWebAppKey)
                }
            }
        }
        webView.webChromeClient = object : WebChromeClient() {
            override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
                if (view == null) return
                if (customWebView != null) { callback?.onCustomViewHidden(); return }
                customWebView = view
                customWebCallback = callback
                carKeyboard.hide()
                fullscreenWebContainer.removeAllViews()
                fullscreenWebContainer.addView(
                    view,
                    FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
                )
                val exitBtn = Button(context).apply {
                    text = "✕ Tam Ekrandan Çık"
                    textSize = 12f; isAllCaps = false; setTextColor(0xFFFFFFFF.toInt())
                    background = ThemeEngine.accentButton3D(context, currentPack(), 10f)
                    setPadding(24, 10, 24, 10)
                    layoutParams = FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                        Gravity.TOP or Gravity.END
                    ).apply { setMargins(16, 16, 16, 16) }
                    setOnClickListener { exitWebFullscreen() }
                }
                fullscreenWebContainer.addView(exitBtn)
                fullscreenWebContainer.visibility = View.VISIBLE
            }
            override fun onHideCustomView() { exitWebFullscreen() }
        }
    }

    private fun exitWebFullscreen() {
        if (customWebView != null) {
            fullscreenWebContainer.removeAllViews()
            fullscreenWebContainer.visibility = View.GONE
            customWebCallback?.onCustomViewHidden()
            customWebView = null
            customWebCallback = null
        }
    }

    private fun showCredentialsDialog(appKey: String) {
        val label = allAppDefinitions[appKey]?.title ?: appKey
        val prefs = getProfilePrefs()
        val box = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; setPadding(40, 24, 40, 12) }
        val etUser = EditText(context).apply {
            hint = "$label E-posta / Telefon / Kullanıcı Adı"
            setText(prefs.getString("cred_${appKey}_user", "") ?: "")
            inputType = InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
        }
        val etPass = EditText(context).apply {
            hint = "$label Şifre"
            setText(prefs.getString("cred_${appKey}_pass", "") ?: "")
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        box.addView(etUser); box.addView(etPass)

        AlertDialog.Builder(context)
            .setTitle("🔑 $label — Beni Hatırla")
            .setMessage("Bilgileriniz sadece aktif Gmail profilinize (${licenseManager.getLoggedInEmail()}) kaydedilir; diğer kullanıcılar göremez.")
            .setView(box)
            .setPositiveButton("Kaydet ve Doldur") { _, _ ->
                prefs.edit()
                    .putString("cred_${appKey}_user", etUser.text.toString().trim())
                    .putString("cred_${appKey}_pass", etPass.text.toString())
                    .apply()
                tryAutoFillSavedCredentials(appKey)
                Toast.makeText(context, "$label bilgileri profilinize kaydedildi.", Toast.LENGTH_SHORT).show()
            }
            .setNeutralButton("Bilgileri Sil") { _, _ ->
                prefs.edit().remove("cred_${appKey}_user").remove("cred_${appKey}_pass").apply()
                Toast.makeText(context, "$label kayıtlı bilgileri silindi.", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("İptal", null)
            .show()
    }

    private fun tryAutoFillSavedCredentials(appKey: String) {
        val prefs = getProfilePrefs()
        val user = prefs.getString("cred_${appKey}_user", "") ?: ""
        val pass = prefs.getString("cred_${appKey}_pass", "") ?: ""
        if (user.isEmpty() || pass.isEmpty()) return
        val uEsc = user.replace("\\", "\\\\").replace("'", "\\'")
        val pEsc = pass.replace("\\", "\\\\").replace("'", "\\'")
        val js = """
            (function() {
                var u = document.querySelector('input[type="email"], input[name="email"], input[name="userLoginId"], input[name="username"], input[name="phone"], input[type="tel"], input[type="text"]');
                var p = document.querySelector('input[type="password"]');
                function setVal(el, val) {
                    if (!el) return;
                    var setter = Object.getOwnPropertyDescriptor(window.HTMLInputElement.prototype, 'value').set;
                    setter.call(el, val);
                    el.dispatchEvent(new Event('input', { bubbles: true }));
                    el.dispatchEvent(new Event('change', { bubbles: true }));
                }
                if (u && !u.value) setVal(u, '$uEsc');
                if (p && !p.value) setVal(p, '$pEsc');
            })();
        """.trimIndent()
        webView.evaluateJavascript(js, null)
    }

    // =========================================================
    // TÜM EKRANLARDA SENKRON MEDYA SES KONTROLÜ (TV, HUD, FİLM, RADYO, WEB)
    // =========================================================
    private fun setupVolumeControls() {
        val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        seekTvVolume.max = maxVol
        seekWebVolume.max = maxVol
        seekRadioVolume.max = maxVol
        syncVolumeUi()

        val seekListener = object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                if (fromUser) setHardwareVolumeStep(progress)
            }
            override fun onStartTrackingTouch(sb: SeekBar?) {}
            override fun onStopTrackingTouch(sb: SeekBar?) {}
        }
        seekTvVolume.setOnSeekBarChangeListener(seekListener)
        seekWebVolume.setOnSeekBarChangeListener(seekListener)
        seekRadioVolume.setOnSeekBarChangeListener(seekListener)

        val stepDown = View.OnClickListener {
            val cur = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
            setHardwareVolumeStep((cur - 1).coerceAtLeast(0))
            if (isFullscreen) showFullscreenHud()
        }
        val stepUp = View.OnClickListener {
            val cur = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
            val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            setHardwareVolumeStep((cur + 1).coerceAtMost(max))
            if (isFullscreen) showFullscreenHud()
        }
        val muteToggle = View.OnClickListener {
            val cur = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
            val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            if (isMuted || cur == 0) {
                isMuted = false
                setHardwareVolumeStep(if (lastNonZeroVolStep > 0) lastNonZeroVolStep else (max / 2).coerceAtLeast(1))
            } else {
                lastNonZeroVolStep = cur
                isMuted = true
                setHardwareVolumeStep(0)
            }
            if (isFullscreen) showFullscreenHud()
        }

        for (b in listOf(btnTvVolDown, btnWebVolDown, btnHudVolDown, btnFilmVolDown, btnRadioVolDown)) {
            b.setOnClickListener(stepDown)
        }
        for (b in listOf(btnTvVolUp, btnWebVolUp, btnHudVolUp, btnFilmVolUp, btnRadioVolUp)) {
            b.setOnClickListener(stepUp)
        }
        for (b in listOf(btnTvMute, btnWebMute, btnHudMute, btnFilmMute, btnRadioMute)) {
            b.setOnClickListener(muteToggle)
        }
    }

    private fun syncVolumeUi() {
        val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val cur = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).coerceIn(0, max)
        val pct = ((cur * 100f) / max).toInt().coerceIn(0, 100)
        seekTvVolume.max = max; seekWebVolume.max = max; seekRadioVolume.max = max
        seekTvVolume.progress = cur; seekWebVolume.progress = cur; seekRadioVolume.progress = cur
        val pctText = "%$pct"
        txtTvVolPercent.text = pctText
        txtWebVolPercent.text = pctText
        txtHudVolPercent.text = pctText
        txtFilmVolPercent.text = pctText
        txtRadioVolPercent.text = pctText
        val icon = if (cur == 0) "🔇" else "🔊"
        btnTvMute.text = icon; btnWebMute.text = icon; btnHudMute.text = icon
        btnFilmMute.text = icon; btnRadioMute.text = icon
    }

    private fun setHardwareVolumeStep(step: Int) {
        val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val target = step.coerceIn(0, max)
        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, target, AudioManager.FLAG_SHOW_UI)
        val ratio = target.toFloat() / max.toFloat()
        val v = if (target == 0) 0f else 1f
        exoPlayer?.volume = v
        filmPlayer?.volume = v
        radioPlayer?.volume = v
        galleryPlayer?.volume = v
        if (panelWeb.visibility == View.VISIBLE) {
            val mutedJs = if (target == 0) "true" else "false"
            webView.evaluateJavascript(
                "(function(){var m=document.querySelectorAll('video,audio');for(var i=0;i<m.length;i++){m[i].muted=$mutedJs;m[i].volume=$ratio;}})();",
                null
            )
        }
        if (target > 0) isMuted = false
        syncVolumeUi()
    }

    // =========================================================
    // DİNLEYİCİLER
    // =========================================================
    private fun setupListeners() {
        btnGateReload.setOnClickListener { gateAuthWebView.reload() }
        btnGateWebKb.setOnClickListener {
            if (carKeyboard.visibility == View.VISIBLE) carKeyboard.hide()
            else carKeyboard.showForWebView(gateAuthWebView)
        }
        btnGateLicKb.setOnClickListener { carKeyboard.showForEditText(editGateLicKey) }
        btnGateActivate.setOnClickListener {
            val mail = licenseManager.getLoggedInEmail() ?: return@setOnClickListener
            val (ok, msg) = licenseManager.activateLicense(editGateLicKey.text.toString(), mail)
            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
            if (ok) { editGateLicKey.text.clear(); checkAuthAndStart() }
        }
        btnGateSwitchEmail.setOnClickListener { performFullLogout() }

        btnOrientHome.setOnClickListener {
            currentOrientMode = when (currentOrientMode) {
                "auto" -> "landscape"; "landscape" -> "portrait"; else -> "auto"
            }
            saveAndApplyOrientation(currentOrientMode)
        }
        btnThemeHome.setOnClickListener {
            val idx = ThemeEngine.themes.indexOfFirst { it.id == currentThemeId }
            val next = ThemeEngine.themes[(idx + 1) % ThemeEngine.themes.size]
            currentThemeId = next.id
            getProfilePrefs().edit().putString("theme_id", currentThemeId).apply()
            applyTheme()
            Toast.makeText(context, "Tema: ${next.name}", Toast.LENGTH_SHORT).show()
        }
        btnToggleEditOrder.setOnClickListener {
            isEditOrderMode = !isEditOrderMode; selectedSwapIndex = -1
            updateEditModeUi(); renderHomeGrid()
        }

        btnGlobalHome.setOnClickListener { showHomeGrid() }
        btnGlobalBack.setOnClickListener { handleGlobalBack() }
        btnWebCredentials.setOnClickListener {
            if (activeWebAppKey.isNotEmpty()) showCredentialsDialog(activeWebAppKey)
        }
        btnGlobalKeyboard.setOnClickListener {
            if (carKeyboard.visibility == View.VISIBLE) carKeyboard.hide()
            else if (panelWeb.visibility == View.VISIBLE) carKeyboard.showForWebView(webView)
            else if (panelTv.visibility == View.VISIBLE) carKeyboard.showForEditText(editChannelSearch)
            else if (panelFilms.visibility == View.VISIBLE) carKeyboard.showForEditText(editFilmSearch)
            else if (panelRadio.visibility == View.VISIBLE) carKeyboard.showForEditText(editRadioSearch)
            else {
                val focused = rootView.findFocus() as? EditText
                if (focused != null) carKeyboard.showForEditText(focused) else carKeyboard.showForWebView(webView)
            }
        }

        // Pro TV Kontrolleri
        btnQuickAddIptv.setOnClickListener { openAppById("settings") }
        btnToggleChannelList.setOnClickListener {
            isChannelListVisible = !isChannelListVisible
            channelListPanel.visibility = if (isChannelListVisible) View.VISIBLE else View.GONE
            val pad = (8 * context.resources.displayMetrics.density).toInt()
            val lp = tvPlayerColumn.layoutParams as LinearLayout.LayoutParams
            lp.rightMargin = if (isChannelListVisible) pad else 0
            tvPlayerColumn.layoutParams = lp
            btnToggleChannelList.text = if (isChannelListVisible) "☰ Liste" else "☰ Aç"
        }
        btnSearchKb.setOnClickListener { carKeyboard.showForEditText(editChannelSearch) }
        btnCategoryFilter.setOnClickListener { showCategoryPicker() }
        btnQualityMode.setOnClickListener { cycleQualityMode() }
        btnResizeMode.setOnClickListener {
            resizeModeState = (resizeModeState + 1) % 3
            when (resizeModeState) {
                0 -> { playerView.resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT; btnResizeMode.text = "📐 Sığdır" }
                1 -> { playerView.resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FILL; btnResizeMode.text = "📐 Doldur" }
                else -> { playerView.resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM; btnResizeMode.text = "📐 Yakın" }
            }
        }
        btnFullscreen.setOnClickListener { toggleTvFullscreen(true) }
        btnExitFullscreen.setOnClickListener { toggleTvFullscreen(false) }
        btnPlayPauseTv.setOnClickListener { handleHardwareMediaToggle() }
        btnFavCurrent.setOnClickListener {
            currentPlayingChannel?.let { toggleFavorite(it) }
                ?: Toast.makeText(context, "Önce bir kanal seçin.", Toast.LENGTH_SHORT).show()
        }
        btnPrevChannel.setOnClickListener { zapChannel(-1) }
        btnNextChannel.setOnClickListener { zapChannel(1) }

        btnHudPrev.setOnClickListener { zapChannel(-1); showFullscreenHud() }
        btnHudNext.setOnClickListener { zapChannel(1); showFullscreenHud() }
        btnHudBackCh.setOnClickListener {
            prevPlayingChannel?.let { prev ->
                val idx = filteredChannels.indexOfFirst { it.url == prev.url }
                if (idx >= 0) playChannelAt(idx) else playStreamDirectly(prev)
                showFullscreenHud()
            } ?: Toast.makeText(context, "Önceki kanal kaydı yok.", Toast.LENGTH_SHORT).show()
        }
        btnHudFav.setOnClickListener {
            currentPlayingChannel?.let { toggleFavorite(it); updateFullscreenHud(); showFullscreenHud() }
        }

        editChannelSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                filterChannels(s?.toString() ?: "", preserveScroll = false)
            }
            override fun afterTextChanged(s: Editable?) {}
        })
        listIptvChannels.setOnItemClickListener { _, _, pos, _ -> playChannelAt(pos) }

        // Sinema / Filmler Kontrolleri
        btnFilmSearchKb.setOnClickListener { carKeyboard.showForEditText(editFilmSearch) }
        btnFilmCategory.setOnClickListener { showFilmCategoryPicker() }
        btnFilmRefresh.setOnClickListener { fetchFilmsCatalog(forceRefresh = true) }
        btnCloseFilmPlayer.setOnClickListener { closeFilmPlayer() }
        editFilmSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                filterFilms(s?.toString() ?: "")
            }
            override fun afterTextChanged(s: Editable?) {}
        })
        gridFilms.setOnItemClickListener { _, _, pos, _ ->
            if (pos in filteredFilms.indices) playFilmItem(filteredFilms[pos])
        }

        // Radyo Kontrolleri
        btnRadioSearchKb.setOnClickListener { carKeyboard.showForEditText(editRadioSearch) }
        btnRadioCategory.setOnClickListener { showRadioCategoryPicker() }
        btnRadioPrev.setOnClickListener { zapRadio(-1) }
        btnRadioNext.setOnClickListener { zapRadio(1) }
        btnRadioPlayPause.setOnClickListener {
            val rp = radioPlayer
            if (rp == null) {
                if (filteredRadios.isNotEmpty()) playRadioAt(0)
            } else if (rp.isPlaying) {
                handleHardwareMediaPause()
            } else {
                handleHardwareMediaPlay()
            }
        }
        btnRadioFav.setOnClickListener {
            currentRadioItem?.let { toggleRadioFavorite(it) }
                ?: Toast.makeText(context, "Önce bir radyo istasyonu seçin.", Toast.LENGTH_SHORT).show()
        }
        editRadioSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                filterRadios(s?.toString() ?: "")
            }
            override fun afterTextChanged(s: Editable?) {}
        })
        listRadioStations.setOnItemClickListener { _, _, pos, _ -> playRadioAt(pos) }

        // Galeri & Yansıtma
        btnGalVideos.setOnClickListener { currentGalleryType = "video"; reloadGallery() }
        btnGalAudio.setOnClickListener { currentGalleryType = "audio"; reloadGallery() }
        btnGalImages.setOnClickListener { currentGalleryType = "image"; reloadGallery() }
        btnGalRefresh.setOnClickListener { (context as? PhoneMainActivity)?.requestMediaPermissions(); reloadGallery() }
        listGalleryItems.setOnItemClickListener { _, _, pos, _ ->
            if (pos in galleryFiles.indices) playGalleryItem(galleryFiles[pos])
        }

        btnStartMirror.setOnClickListener {
            val act = context as? PhoneMainActivity
            if (act != null) act.requestScreenMirrorStart()
            else Toast.makeText(context, "Yansıtmayı önce telefondaki uygulamadan başlatın.", Toast.LENGTH_LONG).show()
        }
        btnStopMirror.setOnClickListener {
            ScreenMirrorManager.stopAll(); refreshMirrorUi()
            Toast.makeText(context, "Ekran yansıtma durduruldu.", Toast.LENGTH_SHORT).show()
        }

        btnWebBack.setOnClickListener { if (webView.canGoBack()) webView.goBack() }
        btnWebReload.setOnClickListener { webView.reload() }
        btnWebKb.setOnClickListener { carKeyboard.showForEditText(editWebUrl) { navigateWebInput() } }
        btnWebGo.setOnClickListener { navigateWebInput() }

        tabM3u.setOnClickListener { showSettingsTab(0) }
        tabXtream.setOnClickListener { showSettingsTab(1) }
        tabThemes.setOnClickListener { showSettingsTab(2) }
        tabLicense.setOnClickListener { showSettingsTab(3) }
        tabGeneral.setOnClickListener { showSettingsTab(4) }

        btnAddM3u.setOnClickListener {
            val name = editM3uName.text.toString().trim()
            val url = editM3uUrl.text.toString().trim()
            if (name.isNotEmpty() && url.isNotEmpty()) {
                playlists.add(PlaylistItem(name, url)); savePlaylists(); renderSettingsPlaylists()
                editM3uName.text.clear(); editM3uUrl.text.clear()
                Toast.makeText(context, "$name eklendi!", Toast.LENGTH_SHORT).show()
            }
        }
        btnAddXtream.setOnClickListener {
            val name = editXtreamName.text.toString().trim().ifEmpty { "Xtream IPTV" }
            var server = editXtreamServer.text.toString().trim()
            val user = editXtreamUser.text.toString().trim()
            val pass = editXtreamPass.text.toString().trim()
            if (server.isEmpty() || user.isEmpty() || pass.isEmpty()) {
                Toast.makeText(context, "Tüm alanları doldurun.", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            if (!server.startsWith("http")) server = "http://$server"
            server = server.trimEnd('/')
            val url = "$server/get.php?username=${Uri.encode(user)}&password=${Uri.encode(pass)}&type=m3u_plus&output=ts"
            playlists.add(PlaylistItem("🔑 $name", url)); savePlaylists(); renderSettingsPlaylists()
            editXtreamName.text.clear(); editXtreamServer.text.clear(); editXtreamUser.text.clear(); editXtreamPass.text.clear()
            Toast.makeText(context, "$name eklendi!", Toast.LENGTH_SHORT).show()
        }

        btnLicKb.setOnClickListener { carKeyboard.showForEditText(editLicenseKey) }
        btnActivateLicense.setOnClickListener {
            val mail = licenseManager.getLoggedInEmail() ?: return@setOnClickListener
            val (ok, msg) = licenseManager.activateLicense(editLicenseKey.text.toString(), mail)
            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
            if (ok) { editLicenseKey.text.clear(); updateLicenseIndicators(); renderAdminKeys() }
        }
        btnLogoutAccount.setOnClickListener { performFullLogout() }
        btnPlanUnl.setOnClickListener { selectedAdminPlan = "UNL1"; styleAdminPlanButtons() }
        btnPlanYr.setOnClickListener { selectedAdminPlan = "YR01"; styleAdminPlanButtons() }
        btnPlanMo.setOnClickListener { selectedAdminPlan = "MO01"; styleAdminPlanButtons() }
        btnAdminGenerateKey.setOnClickListener {
            if (!licenseManager.isAdmin(licenseManager.getLoggedInEmail())) return@setOnClickListener
            val target = editAdminTargetEmail.text.toString().trim()
            if (!target.contains("@")) {
                Toast.makeText(context, "Müşteri Gmail adresini girin.", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val created = licenseManager.generateLicenseKey(target, selectedAdminPlan, editAdminNote.text.toString())
                ?: return@setOnClickListener
            copyToClipboard(created.key)
            editAdminTargetEmail.text.clear(); editAdminNote.text.clear()
            adminCurrentPage = 1; renderAdminKeys()
            Toast.makeText(context, "Üretildi ve kopyalandı: ${created.key}", Toast.LENGTH_LONG).show()
        }

        btnPageSize20.setOnClickListener { adminPageSize = 20; adminCurrentPage = 1; renderAdminKeys() }
        btnPageSize30.setOnClickListener { adminPageSize = 30; adminCurrentPage = 1; renderAdminKeys() }
        btnPageSize50.setOnClickListener { adminPageSize = 50; adminCurrentPage = 1; renderAdminKeys() }
        btnPageSize100.setOnClickListener { adminPageSize = 100; adminCurrentPage = 1; renderAdminKeys() }
        btnAdminRefresh.setOnClickListener { renderAdminKeys(); Toast.makeText(context, "Liste yenilendi.", Toast.LENGTH_SHORT).show() }
        btnFilterAll.setOnClickListener { adminFilterStatus = "ALL"; adminCurrentPage = 1; renderAdminKeys() }
        btnFilterActive.setOnClickListener { adminFilterStatus = "ACTIVE"; adminCurrentPage = 1; renderAdminKeys() }
        btnFilterUnused.setOnClickListener { adminFilterStatus = "UNUSED"; adminCurrentPage = 1; renderAdminKeys() }
        btnFilterExpired.setOnClickListener { adminFilterStatus = "EXPIRED"; adminCurrentPage = 1; renderAdminKeys() }
        btnFilterRevoked.setOnClickListener { adminFilterStatus = "REVOKED"; adminCurrentPage = 1; renderAdminKeys() }
        btnFilterDeleted.setOnClickListener { adminFilterStatus = "DELETED"; adminCurrentPage = 1; renderAdminKeys() }
        btnAdminSearchKb.setOnClickListener { carKeyboard.showForEditText(editAdminSearch) }
        editAdminSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                adminSearchQuery = s?.toString()?.trim() ?: ""; adminCurrentPage = 1; renderAdminKeys()
            }
            override fun afterTextChanged(s: Editable?) {}
        })
        btnAdminPrevPage.setOnClickListener { if (adminCurrentPage > 1) { adminCurrentPage--; renderAdminKeys() } }
        btnAdminNextPage.setOnClickListener { adminCurrentPage++; renderAdminKeys() }

        btnCheckUpdate.setOnClickListener {
            UpdateManager.checkForUpdate(
                context = context,
                manualCheck = true,
                isPhoneDevice = isPhoneDevice
            ) { statusText ->
                txtUpdateStatus.text = statusText
            }
        }
        btnSetOrientAuto.setOnClickListener { saveAndApplyOrientation("auto") }
        btnSetOrientLand.setOnClickListener { saveAndApplyOrientation("landscape") }
        btnSetOrientPort.setOnClickListener {
