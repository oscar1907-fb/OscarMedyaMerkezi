package com.arac.medyamerkezi

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.res.ColorStateList
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Outline
import android.graphics.PointF
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.provider.MediaStore
import android.provider.Settings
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
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.inputmethod.InputMethodManager
import android.webkit.CookieManager
import android.webkit.GeolocationPermissions
import android.webkit.PermissionRequest
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceError
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.CompoundButton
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
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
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
import com.bumptech.glide.load.engine.DiskCacheStrategy
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Collections
import java.util.Date
import java.util.Locale

@OptIn(UnstableApi::class)
class KokpitController(private val context: Context, private val rootView: View) {

    data class PlaylistItem(
        val name: String,
        val url: String,
        val isShared: Boolean = false,
        val sharedId: String? = null,
        val isDefault: Boolean = false
    )
    data class MediaFileItem(val title: String, val uri: Uri, val type: String)
    data class AppTile(val id: String, val title: String, val url: String = "", val supportsCredentials: Boolean = false)
    private data class SeriesEpisode(
        val item: ProStreamEngine.StreamItem,
        val season: Int,
        val episode: Int,
        val label: String
    )
    private data class SeriesShow(
        val title: String,
        val poster: String,
        val group: String,
        val episodes: List<SeriesEpisode>
    )
    private sealed class SeriesBrowserEntry {
        data class ShowFolder(val show: SeriesShow) : SeriesBrowserEntry()
        data class SeasonFolder(val season: Int, val episodes: List<SeriesEpisode>) : SeriesBrowserEntry()
        data class EpisodeItem(val episode: SeriesEpisode) : SeriesBrowserEntry()
    }
    private enum class SeriesBrowseLevel { SHOWS, SEASONS, EPISODES }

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
    private val btnNotificationsHome = rootView.findViewById(R.id.btnNotificationsHome) as Button
    private val btnOrientHome = rootView.findViewById(R.id.btnOrientHome) as Button
    private val btnThemeHome = rootView.findViewById(R.id.btnThemeHome) as Button
    private val btnToggleEditOrder = rootView.findViewById(R.id.btnToggleEditOrder) as Button
    private val txtEditHint = rootView.findViewById(R.id.txtEditHint) as TextView
    private val homeGridContainer = rootView.findViewById(R.id.homeGridContainer) as LinearLayout
    private val homeGridScroll = rootView.findViewById(R.id.homeGridScroll) as ScrollView

    // Çalışma Alanı & Üst Bar
    private val panelWorkspace = rootView.findViewById(R.id.panelWorkspace) as LinearLayout
    private val workspaceTopBar = rootView.findViewById(R.id.workspaceTopBar) as LinearLayout
    private val topBarDivider = rootView.findViewById(R.id.topBarDivider) as View
    private val btnGlobalBack = rootView.findViewById(R.id.btnGlobalBack) as Button
    private val btnGlobalHome = rootView.findViewById(R.id.btnGlobalHome) as Button
    private val btnToggleSidebar = rootView.findViewById(R.id.btnToggleSidebar) as Button
    private val txtWorkspaceTitle = rootView.findViewById(R.id.txtWorkspaceTitle) as TextView
    private val btnToggleWebVol = rootView.findViewById(R.id.btnToggleWebVol) as Button
    private val btnToggleWebFull = rootView.findViewById(R.id.btnToggleWebFull) as Button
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
    private val panelSeries = rootView.findViewById(R.id.panelSeries) as FrameLayout
    private val panelRadio = rootView.findViewById(R.id.panelRadio) as LinearLayout
    private val panelGallery = rootView.findViewById(R.id.panelGallery) as LinearLayout
    private val panelMirror = rootView.findViewById(R.id.panelMirror) as LinearLayout
    private val panelWeb = rootView.findViewById(R.id.panelWeb) as LinearLayout
    private val panelSettings = rootView.findViewById(R.id.panelSettings) as LinearLayout

    // Bölünmüş Pro TV & IPTV Bileşenleri
    private val tvPlayerColumn = rootView.findViewById(R.id.tvPlayerColumn) as LinearLayout
    private val tvTopBar = rootView.findViewById(R.id.tvTopBar) as LinearLayout
    private val txtNowPlaying = rootView.findViewById(R.id.txtNowPlaying) as TextView
    private val txtTvBrandTitle = rootView.findViewById(R.id.txtTvBrandTitle) as TextView
    private val btnTvHome = rootView.findViewById(R.id.btnTvHome) as Button
    private val txtTvClock = rootView.findViewById(R.id.txtTvClock) as TextView
    private val btnFavCurrent = rootView.findViewById(R.id.btnFavCurrent) as Button
    private val btnToggleChannelList = rootView.findViewById(R.id.btnToggleChannelList) as Button
    private val btnQuickAddIptv = rootView.findViewById(R.id.btnQuickAddIptv) as Button
    private val tvPreviewFrame = rootView.findViewById(R.id.tvPreviewFrame) as FrameLayout
    private val playerView = rootView.findViewById(R.id.playerView) as PlayerView
    private val tvZappingOverlay = rootView.findViewById(R.id.tvZappingOverlay) as LinearLayout
    private val txtZappingChannel = rootView.findViewById(R.id.txtZappingChannel) as TextView
    private val btnExitFullscreen = rootView.findViewById(R.id.btnExitFullscreen) as Button
    private val btnTvHomeFullscreen = rootView.findViewById(R.id.btnTvHomeFullscreen) as Button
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
    private val btnPlayPauseTv = rootView.findViewById(R.id.btnPlayPauseTv) as Button
    private val btnTvMute = rootView.findViewById(R.id.btnTvMute) as Button
    private val btnTvVolDown = rootView.findViewById(R.id.btnTvVolDown) as Button
    private val seekTvVolume = rootView.findViewById(R.id.seekTvVolume) as SeekBar
    private val btnTvVolUp = rootView.findViewById(R.id.btnTvVolUp) as Button
    private val txtTvVolPercent = rootView.findViewById(R.id.txtTvVolPercent) as TextView
    private val tvManosBottomBar = rootView.findViewById(R.id.tvManosBottomBar) as LinearLayout
    private val btnPrevChannel = rootView.findViewById(R.id.btnPrevChannel) as Button
    private val btnNextChannel = rootView.findViewById(R.id.btnNextChannel) as Button
    private val btnTvQuickSearch = rootView.findViewById(R.id.btnTvQuickSearch) as Button
    private val btnFullscreen = rootView.findViewById(R.id.btnFullscreen) as Button
    private val btnResizeMode = rootView.findViewById(R.id.btnResizeMode) as Button
    private val btnQualityMode = rootView.findViewById(R.id.btnQualityMode) as Button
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
    private val btnFilmHome = rootView.findViewById(R.id.btnFilmHome) as Button
    private val btnFilmSearchKb = rootView.findViewById(R.id.btnFilmSearchKb) as Button
    private val btnFilmCategory = rootView.findViewById(R.id.btnFilmCategory) as Button
    private val btnFilmRefresh = rootView.findViewById(R.id.btnFilmRefresh) as Button
    private val txtFilmStatus = rootView.findViewById(R.id.txtFilmStatus) as TextView
    private val gridFilms = rootView.findViewById(R.id.gridFilms) as GridView
    private val filmPlayerContainer = rootView.findViewById(R.id.filmPlayerContainer) as FrameLayout
    private val filmPlayerView = rootView.findViewById(R.id.filmPlayerView) as PlayerView
    private val filmTopOverlay = rootView.findViewById(R.id.filmTopOverlay) as LinearLayout
    private val txtFilmPlayingTitle = rootView.findViewById(R.id.txtFilmPlayingTitle) as TextView
    private val btnFilmMute = rootView.findViewById(R.id.btnFilmMute) as Button
    private val btnFilmVolDown = rootView.findViewById(R.id.btnFilmVolDown) as Button
    private val txtFilmVolPercent = rootView.findViewById(R.id.txtFilmVolPercent) as TextView
    private val btnFilmVolUp = rootView.findViewById(R.id.btnFilmVolUp) as Button
    private val btnCloseFilmPlayer = rootView.findViewById(R.id.btnCloseFilmPlayer) as Button
    private val btnFilmPlayerHome = rootView.findViewById(R.id.btnFilmPlayerHome) as Button

    // Dizi Kataloğu
    private val seriesBrowserLayout = rootView.findViewById(R.id.seriesBrowserLayout) as LinearLayout
    private val editSeriesSearch = rootView.findViewById(R.id.editSeriesSearch) as EditText
    private val btnSeriesHome = rootView.findViewById(R.id.btnSeriesHome) as Button
    private val btnSeriesSearchKb = rootView.findViewById(R.id.btnSeriesSearchKb) as Button
    private val btnSeriesRefresh = rootView.findViewById(R.id.btnSeriesRefresh) as Button
    private val btnSeriesBack = rootView.findViewById(R.id.btnSeriesBack) as Button
    private val btnSeriesCategory = rootView.findViewById(R.id.btnSeriesCategory) as Button
    private val txtSeriesStatus = rootView.findViewById(R.id.txtSeriesStatus) as TextView
    private val txtSelectedSeriesTitle = rootView.findViewById(R.id.txtSelectedSeriesTitle) as TextView
    private val gridSeries = rootView.findViewById(R.id.gridSeries) as GridView

    // Renkli & Hareketli Radyo Bileşenleri
    private val radioListPanel = rootView.findViewById(R.id.radioListPanel) as LinearLayout
    private val editRadioSearch = rootView.findViewById(R.id.editRadioSearch) as EditText
    private val btnRadioSearchKb = rootView.findViewById(R.id.btnRadioSearchKb) as Button
    private val btnRadioCategory = rootView.findViewById(R.id.btnRadioCategory) as Button
    private val btnRadioHome = rootView.findViewById(R.id.btnRadioHome) as Button
    private val gridRadioStations = rootView.findViewById(R.id.gridRadioStations) as GridView
    private val txtRadioTopName = rootView.findViewById(R.id.txtRadioTopName) as TextView
    private val txtRadioBrandTitle = rootView.findViewById(R.id.txtRadioBrandTitle) as TextView
    private val btnRadioFav = rootView.findViewById(R.id.btnRadioFav) as Button
    private val txtRadioClock = rootView.findViewById(R.id.txtRadioClock) as TextView
    private val radioNowCard = rootView.findViewById(R.id.radioNowCard) as LinearLayout
    private val radioEmblemBox = rootView.findViewById(R.id.radioEmblemBox) as FrameLayout
    private val txtRadioEmblem = rootView.findViewById(R.id.txtRadioEmblem) as TextView
    private val txtRadioNowName = rootView.findViewById(R.id.txtRadioNowName) as TextView
    private val txtRadioNowGroup = rootView.findViewById(R.id.txtRadioNowGroup) as TextView
    private val txtRadioStatus = rootView.findViewById(R.id.txtRadioStatus) as TextView
    private val radioWaveView = rootView.findViewById(R.id.radioWaveView) as RadioWaveView
    private val btnRadioPrev = rootView.findViewById(R.id.btnRadioPrev) as Button
    private val btnRadioPlayPause = rootView.findViewById(R.id.btnRadioPlayPause) as Button
    private val btnRadioNext = rootView.findViewById(R.id.btnRadioNext) as Button
    private val btnRadioMute = rootView.findViewById(R.id.btnRadioMute) as Button
    private val btnRadioVolDown = rootView.findViewById(R.id.btnRadioVolDown) as Button
    private val seekRadioVolume = rootView.findViewById(R.id.seekRadioVolume) as SeekBar
    private val btnRadioVolUp = rootView.findViewById(R.id.btnRadioVolUp) as Button
    private val txtRadioVolPercent = rootView.findViewById(R.id.txtRadioVolPercent) as TextView

    // Galeri Bileşenleri
    private val btnGalVideos = rootView.findViewById(R.id.btnGalVideos) as Button
    private val btnGalleryHome = rootView.findViewById(R.id.btnGalleryHome) as Button
    private val btnGalAudio = rootView.findViewById(R.id.btnGalAudio) as Button
    private val btnGalImages = rootView.findViewById(R.id.btnGalImages) as Button
    private val btnGalRefresh = rootView.findViewById(R.id.btnGalRefresh) as Button
    private val galleryToolbar = rootView.findViewById(R.id.galleryToolbar) as LinearLayout
    private val galleryContentRow = rootView.findViewById(R.id.galleryContentRow) as LinearLayout
    private val listGalleryItems = rootView.findViewById(R.id.listGalleryItems) as ListView
    private val editGallerySearch = rootView.findViewById(R.id.editGallerySearch) as EditText
    private val btnGallerySearchKeyboard = rootView.findViewById(R.id.btnGallerySearchKeyboard) as Button
    private val btnGalleryClearSearch = rootView.findViewById(R.id.btnGalleryClearSearch) as Button
    private val txtGalleryCount = rootView.findViewById(R.id.txtGalleryCount) as TextView
    private val galleryPreviewFrame = rootView.findViewById(R.id.galleryPreviewFrame) as FrameLayout
    private val galleryFullscreenControls = rootView.findViewById(R.id.galleryFullscreenControls) as LinearLayout
    private val btnGalleryEnterFullscreen = rootView.findViewById(R.id.btnGalleryEnterFullscreen) as Button
    private val btnGalleryResize = rootView.findViewById(R.id.btnGalleryResize) as Button
    private val btnGalleryExitFullscreen = rootView.findViewById(R.id.btnGalleryExitFullscreen) as Button
    private val btnGalleryHomeFullscreen = rootView.findViewById(R.id.btnGalleryHomeFullscreen) as Button
    private val galleryPlayerView = rootView.findViewById(R.id.galleryPlayerView) as PlayerView
    private val galleryImageView = rootView.findViewById(R.id.galleryImageView) as ImageView

    // Ekran Yansıtma Bileşenleri
    private val txtMirrorStatus = rootView.findViewById(R.id.txtMirrorStatus) as TextView
    private val btnMirrorHome = rootView.findViewById(R.id.btnMirrorHome) as Button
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
    private val webContentContainer = rootView.findViewById(R.id.webContentContainer) as FrameLayout
    private val webBottomMediaBar = rootView.findViewById(R.id.webBottomMediaBar) as LinearLayout
    private val btnWebMute = rootView.findViewById(R.id.btnWebMute) as Button
    private val btnWebVolDown = rootView.findViewById(R.id.btnWebVolDown) as Button
    private val seekWebVolume = rootView.findViewById(R.id.seekWebVolume) as SeekBar
    private val btnWebVolUp = rootView.findViewById(R.id.btnWebVolUp) as Button
    private val txtWebVolPercent = rootView.findViewById(R.id.txtWebVolPercent) as TextView
    private val fullscreenWebContainer = rootView.findViewById(R.id.fullscreenWebContainer) as FrameLayout

    // Sol Menülü Ayarlar
    private val settingsLeftMenu = rootView.findViewById(R.id.settingsLeftMenu) as LinearLayout
    private val txtSettingsMenuHeader = rootView.findViewById(R.id.txtSettingsMenuHeader) as TextView
    private val btnSettingsHome = rootView.findViewById(R.id.btnSettingsHome) as Button
    private val settingsMenuDivider = rootView.findViewById(R.id.settingsMenuDivider) as View
    private val tabM3u = rootView.findViewById(R.id.tabM3u) as Button
    private val tabXtream = rootView.findViewById(R.id.tabXtream) as Button
    private val tabPlayer = rootView.findViewById(R.id.tabPlayer) as Button
    private val tabThemes = rootView.findViewById(R.id.tabThemes) as Button
    private val tabLicense = rootView.findViewById(R.id.tabLicense) as Button
    private val tabGeneral = rootView.findViewById(R.id.tabGeneral) as Button
    private val tabHomeScreen = rootView.findViewById(R.id.tabHomeScreen) as Button
    private val secHomeScreen = rootView.findViewById(R.id.secHomeScreen) as ScrollView
    private val secHomeScreenBox = rootView.findViewById(R.id.secHomeScreenBox) as LinearLayout
    private val txtHomeGridTitle = rootView.findViewById(R.id.txtHomeGridTitle) as TextView
    private val txtHomeGridDescription = rootView.findViewById(R.id.txtHomeGridDescription) as TextView
    private val txtHomeGridSizeLabel = rootView.findViewById(R.id.txtHomeGridSizeLabel) as TextView
    private val txtHomeGridTip = rootView.findViewById(R.id.txtHomeGridTip) as TextView
    private val txtHomeGridInfo = rootView.findViewById(R.id.txtHomeGridInfo) as TextView
    private val btnGridAuto = rootView.findViewById(R.id.btnGridAuto) as Button
    private val btnGridCompact = rootView.findViewById(R.id.btnGridCompact) as Button
    private val btnGridComfortable = rootView.findViewById(R.id.btnGridComfortable) as Button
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
    private lateinit var txtXtreamListHeader: TextView
    private lateinit var xtreamAccountsContainer: LinearLayout

    // TV & Sistem Tercihleri + Sağlık Kontrolü
    private val secPlayerSystem = rootView.findViewById(R.id.secPlayerSystem) as ScrollView
    private val cardTvPrefs = rootView.findViewById(R.id.cardTvPrefs) as LinearLayout
    private val txtTvPrefsTitle = rootView.findViewById(R.id.txtTvPrefsTitle) as TextView
    private val txtTvStartModeLabel = rootView.findViewById(R.id.txtTvStartModeLabel) as TextView
    private val btnTvStartPreview = rootView.findViewById(R.id.btnTvStartPreview) as Button
    private val btnTvStartFull = rootView.findViewById(R.id.btnTvStartFull) as Button
    private val btnTvAutoResumeToggle = rootView.findViewById(R.id.btnTvAutoResumeToggle) as Button
    private val btnKeepScreenOnToggle = rootView.findViewById(R.id.btnKeepScreenOnToggle) as Button
    private val txtDefQualLabel = rootView.findViewById(R.id.txtDefQualLabel) as TextView
    private val btnDefQualAuto = rootView.findViewById(R.id.btnDefQualAuto) as Button
    private val btnDefQual1080 = rootView.findViewById(R.id.btnDefQual1080) as Button
    private val btnDefQual720 = rootView.findViewById(R.id.btnDefQual720) as Button
    private val btnDefQual480 = rootView.findViewById(R.id.btnDefQual480) as Button
    private val cardSystemHealth = rootView.findViewById(R.id.cardSystemHealth) as LinearLayout
    private val txtHealthTitle = rootView.findViewById(R.id.txtHealthTitle) as TextView
    private val btnRefreshHealth = rootView.findViewById(R.id.btnRefreshHealth) as Button
    private val txtHealthNotif = rootView.findViewById(R.id.txtHealthNotif) as TextView
    private val btnFixHealthNotif = rootView.findViewById(R.id.btnFixHealthNotif) as Button
    private val txtHealthBattery = rootView.findViewById(R.id.txtHealthBattery) as TextView
    private val btnFixHealthBattery = rootView.findViewById(R.id.btnFixHealthBattery) as Button
    private val cardMaintenance = rootView.findViewById(R.id.cardMaintenance) as LinearLayout
    private val txtMaintenanceTitle = rootView.findViewById(R.id.txtMaintenanceTitle) as TextView
    private val btnClearCacheOnly = rootView.findViewById(R.id.btnClearCacheOnly) as Button

    private val secThemes = rootView.findViewById(R.id.secThemes) as ScrollView
    private val themeButtonsContainer = rootView.findViewById(R.id.themeButtonsContainer) as LinearLayout

    // Lisans & Yönetici
    private val secLicense = rootView.findViewById(R.id.secLicense) as ScrollView
    private val licStatusCard = rootView.findViewById(R.id.licStatusCard) as LinearLayout
    private val txtLicStatusTitle = rootView.findViewById(R.id.txtLicStatusTitle) as TextView
    private val txtLicDeviceId = rootView.findViewById(R.id.txtLicDeviceId) as TextView
    private val txtLicCountdown = rootView.findViewById(R.id.txtLicCountdown) as TextView
    private val editLicenseKey = rootView.findViewById(R.id.editLicenseKey) as EditText
    private val editLicenseEmail = rootView.findViewById(R.id.editLicenseEmail) as EditText
    private val checkLicenseRememberMe = rootView.findViewById(R.id.checkLicenseRememberMe) as CheckBox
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

    // Genel Ayarlar, Güncelleme & Uygulama Gizle/Göster
    private val secGeneral = rootView.findViewById(R.id.secGeneral) as ScrollView
    private val secGeneralBox = rootView.findViewById(R.id.secGeneralBox) as LinearLayout
    private val updateCardBox = rootView.findViewById(R.id.updateCardBox) as LinearLayout
    private val txtUpdateVersionInfo = rootView.findViewById(R.id.txtUpdateVersionInfo) as TextView
    private val btnCheckUpdate = rootView.findViewById(R.id.btnCheckUpdate) as Button
    private val txtOrientLabel = rootView.findViewById(R.id.txtOrientLabel) as TextView
    private val btnSetOrientAuto = rootView.findViewById(R.id.btnSetOrientAuto) as Button
    private val btnSetOrientLand = rootView.findViewById(R.id.btnSetOrientLand) as Button
    private val btnSetOrientPort = rootView.findViewById(R.id.btnSetOrientPort) as Button
    private val txtFilmM3uLabel = rootView.findViewById(R.id.txtFilmM3uLabel) as TextView
    private val editFilmM3uUrl = rootView.findViewById(R.id.editFilmM3uUrl) as EditText
    private val btnSaveFilmM3u = rootView.findViewById(R.id.btnSaveFilmM3u) as Button
    private val btnGoogleSignIn = rootView.findViewById(R.id.btnGoogleSignIn) as Button
    private val btnOpenLicenseGate = rootView.findViewById(R.id.btnOpenLicenseGate) as Button
    private val txtAppVisibilityLabel = rootView.findViewById(R.id.txtAppVisibilityLabel) as TextView
    private val appVisibilityContainer = rootView.findViewById(R.id.appVisibilityContainer) as LinearLayout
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
    private val gateLoginSection = rootView.findViewById(R.id.gateLoginSection) as LinearLayout
    private val editGateEmail = rootView.findViewById(R.id.editGateEmail) as EditText
    private val editGatePassword = rootView.findViewById(R.id.editGatePassword) as EditText
    private val checkGateRememberMe = rootView.findViewById(R.id.checkGateRememberMe) as CheckBox
    private val btnGateActivate = rootView.findViewById(R.id.btnGateActivate) as Button
    private val btnGateSwitchEmail = rootView.findViewById(R.id.btnGateSwitchEmail) as Button
    private var gateReturnToSettings = false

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
    private var webControlsBar: LinearLayout? = null
    private var webFullscreenSidebarWasVisible = false
    private var webFullscreenTopBarWasVisible = false
    private var channelAdapter: ArrayAdapter<ProStreamEngine.StreamItem>? = null
    private var filmAdapter: ArrayAdapter<ProStreamEngine.StreamItem>? = null
    private var radioAdapter: ArrayAdapter<ProStreamEngine.StreamItem>? = null
    private var seriesAdapter: ArrayAdapter<SeriesBrowserEntry>? = null

    private val playlists = mutableListOf<PlaylistItem>()
    private val xtreamPlaylists = mutableListOf<PlaylistItem>()
    private val favoriteChannels = mutableListOf<ProStreamEngine.StreamItem>()
    private val favoriteIptvChannels = mutableListOf<ProStreamEngine.StreamItem>()
    private val allChannels = mutableListOf<ProStreamEngine.StreamItem>()
    private val filteredChannels = mutableListOf<ProStreamEngine.StreamItem>()

    private val allFilms = mutableListOf<ProStreamEngine.StreamItem>()
    private val filteredFilms = mutableListOf<ProStreamEngine.StreamItem>()
    private val allSeriesShows = mutableListOf<SeriesShow>()
    private val visibleSeriesShows = mutableListOf<SeriesShow>()
    private val seriesGridItems = mutableListOf<SeriesBrowserEntry>()
    private var seriesBrowseLevel = SeriesBrowseLevel.SHOWS
    private var selectedSeriesShow: SeriesShow? = null
    private var selectedSeriesSeason: Int? = null
    private var selectedSeriesCategory = "ALL"
    private val sharedMediaSources = mutableListOf<SharedMediaSource>()
    private var sharedCatalogLoadError: String? = null
    private var selectedFilmCategory = "ALL"
    private var currentFilmItem: ProStreamEngine.StreamItem? = null
    private var isSeriesPlayback = false
    private var filmTriedHls = false

    private val allRadios = mutableListOf<ProStreamEngine.StreamItem>()
    private val filteredRadios = mutableListOf<ProStreamEngine.StreamItem>()
    private val favoriteRadioUrls = LinkedHashSet<String>()
    private var selectedRadioCategory = "ALL"
    private var currentRadioItem: ProStreamEngine.StreamItem? = null
    private var currentRadioIndex = -1

    private val galleryFiles = mutableListOf<MediaFileItem>()
    private val appTiles = mutableListOf<AppTile>()
    private val hiddenAppIds = LinkedHashSet<String>()
    private val navHistory = mutableListOf<String>()

    private val allAppDefinitions: Map<String, AppTile> = linkedMapOf(
        "youtube" to AppTile("youtube", "YouTube", "https://m.youtube.com", false),
        "ytmusic" to AppTile("ytmusic", "YouTube Music", "https://music.youtube.com", false),
        "ytkids" to AppTile("ytkids", "YouTube Kids", "https://www.youtubekids.com", false),
        "tv" to AppTile("tv", "Canlı TV"),
        "iptv" to AppTile("iptv", "IPTV Oynatıcı"),
        "films" to AppTile("films", "Filmler"),
        "series" to AppTile("series", "Diziler"),
        "radio" to AppTile("radio", "Radyo"),
        "netflix" to AppTile("netflix", "Netflix", "https://www.netflix.com/tr/login", true),
        "bein" to AppTile("bein", "beIN CONNECT", "https://www.beinconnect.com.tr", true),
        "tod" to AppTile("tod", "TOD", "https://www.todtv.com.tr", true),
        "disney" to AppTile("disney", "Disney+", "https://www.disneyplus.com/tr-tr/login", true),
        "prime" to AppTile("prime", "Prime Video", "https://www.primevideo.com", true),
        "hbomax" to AppTile("hbomax", "HBO Max", "https://play.max.com", true),
        "exxen" to AppTile("exxen", "Exxen", "https://www.exxen.com/tr/sign-in", true),
        "puhutv" to AppTile("puhutv", "puhutv", "https://puhutv.com", true),
        "gain" to AppTile("gain", "GAİN", "https://www.gain.tv", true),
        "mubi" to AppTile("mubi", "MUBI", "https://mubi.com/tr/login", true),
        "facebook" to AppTile("facebook", "Facebook", "https://m.facebook.com", true),
        "instagram" to AppTile("instagram", "Instagram", "https://www.instagram.com/accounts/login/", true),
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
    private var homeGridSizeMode = "auto"
    private var lastHomeGridWidth = 0
    private var lastHomeGridHeight = 0
    private var isIptvActiveMode = false
    private var pendingIptvAccountIndex = -1
    private var currentPlayingChannel: ProStreamEngine.StreamItem? = null
    private var prevPlayingChannel: ProStreamEngine.StreamItem? = null
    private var currentChannelIndex = -1
    private var resumeTvAfterNavigation = false
    private var resumeTvAfterSurfaceLoss = false
    private var resumeFilmAfterSurfaceLoss = false
    private var resumeRadioAfterSurfaceLoss = false
    private var resumeGalleryAfterSurfaceLoss = false
    private var currentPlaylistIndex = 0
    private var selectedCategory = "ALL"
    private var selectedMaxQuality = 0
    private var tvStartFullscreen = false
    private var tvAutoResumeLast = true
    private var keepScreenOnPref = true
    private var liveResolutionText = ""
    private var triedHls = false
    private var triedFallbackUa = false
    private var usingHls = false
    private var typeSaved = false
    private var isChannelListVisible = true
    private var isWebImmersive = false
    private var webImmersiveSidebarWasVisible = false
    private var webImmersiveTopBarWasVisible = false
    private var webImmersiveBrowserBarWasVisible = false
    private var webImmersiveBottomBarWasVisible = false
    private var webShowAddressBar = false
    private var hasUnreadAnnouncement = false
    private var currentGalleryType = "video"
    private var isGalleryFullscreen = false
    private var galleryResizeMode = 0
    private var currentGalleryItem: MediaFileItem? = null
    private val allGalleryFiles = mutableListOf<MediaFileItem>()
    private var galleryLoadGeneration = 0
    private var isReleased = false
    private var currentSettingsTab = 0
    private var selectedAdminPlan = "UNL1"
    private var isFullscreen = false
    private var isMuted = false
    private var lastNonZeroVolStep = 8
    private var resizeModeState = 0
    private var isEditOrderMode = false
    private var selectedSwapIndex = -1
    private var activeWebAppKey = ""
    private var activeWebAppId = ""
    private var activeWebSupportsCredentials = false
    private var activeInRootModal: View? = null
    private var webControlsHandle: View? = null
    private val webRevealFallback = Runnable {
        if (panelWeb.visibility == View.VISIBLE) webView.visibility = View.VISIBLE
    }
    private var lastWebMediaPlaying: Boolean? = null
    private var lastLicenseIndicatorsUpdateMs = -20_000L

    private var adminFilterStatus = "ALL"
    private var adminPageSize = 20
    private var adminCurrentPage = 1
    private var adminSearchQuery = ""

    private val qualityOptions = intArrayOf(0, 1080, 720, 480)
    private val remoteConfigRefreshIntervalMs = 30_000L
    private var lastRemoteConfigRefreshMs = 0L
    private val hideHudRunnable = Runnable {
        tvFullscreenHud.visibility = View.GONE
        btnExitFullscreen.visibility = View.GONE
        btnTvHomeFullscreen.visibility = View.GONE
    }
    private val hideWebControlsRunnable = Runnable {
        webControlsBar?.animate()
            ?.alpha(0f)
            ?.setDuration(180L)
            ?.withEndAction {
                webControlsBar?.visibility = View.GONE
                webControlsHandle?.visibility = View.VISIBLE
            }
            ?.start()
    }
    private val hideGalleryFullscreenControlsRunnable = Runnable {
        if (isGalleryFullscreen) galleryFullscreenControls.visibility = View.GONE
    }
    private val restoreQualityRunnable = Runnable {
        exoPlayer?.let { ProStreamEngine.applyQuality(it, selectedMaxQuality, forceLowestForFastStart = false) }
    }
    private val webMediaPollRunnable = object : Runnable {
        override fun run() {
            if (panelWeb.visibility != View.VISIBLE || activeWebAppId.isEmpty() || isReleased) return
            webView.evaluateJavascript(
                "(function(){return Array.from(document.querySelectorAll('video,audio')).some(function(m){return !m.paused&&!m.ended&&m.readyState>2;});})()"
            ) { result ->
                val playing = result == "true"
                if (lastWebMediaPlaying != playing) {
                    lastWebMediaPlaying = playing
                    val appTitle = allAppDefinitions[activeWebAppId]?.title ?: activeWebAppId
                    carMediaSession?.updatePlayback(playing, appTitle, "Web Medya", requestFocus = false)
                }
            }
            mainHandler.postDelayed(this, 1200L)
        }
    }

    private val tickerRunnable = object : Runnable {
        override fun run() {
            val timeStr = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
            txtClock.text = timeStr
            txtHomeClock.text = timeStr
            txtTvClock.text = timeStr
            txtRadioClock.text = timeStr
            val now = SystemClock.elapsedRealtime()
            if (now - lastLicenseIndicatorsUpdateMs >= 1_000L) {
                lastLicenseIndicatorsUpdateMs = now
                updateLicenseIndicators()
            }
            if (now - lastRemoteConfigRefreshMs >= remoteConfigRefreshIntervalMs) {
                lastRemoteConfigRefreshMs = now
                refreshRemoteConfig()
            }
            mainHandler.postDelayed(this, 1000)
        }
    }

    private fun currentPack(): ThemeEngine.ThemePack = ThemeEngine.byId(currentThemeId)

    private fun getGlobalPrefs(): SharedPreferences =
        context.getSharedPreferences("Oscar_SecureGlobal", Context.MODE_PRIVATE)

    private fun getProfilePrefs(): SharedPreferences {
        val mail = licenseManager.getLoggedInEmail() ?: "varsayilan"
        val safeKey = mail.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]"), "_")
        return context.getSharedPreferences("Oscar_Profile_$safeKey", Context.MODE_PRIVATE)
    }

    private fun activePlaylists(): MutableList<PlaylistItem> =
        if (isIptvActiveMode) xtreamPlaylists else playlists

    private fun activeFavorites(): MutableList<ProStreamEngine.StreamItem> =
        if (isIptvActiveMode) favoriteIptvChannels else favoriteChannels

    private fun dp(v: Int): Int = (v * context.resources.displayMetrics.density).toInt()

    private fun dismissInRootModal() {
        activeInRootModal?.let(rootKokpitFrame::removeView)
        activeInRootModal = null
        if (::carKeyboard.isInitialized) carKeyboard.hide()
    }

    private fun showInRootDialog(
        title: String,
        message: String? = null,
        content: View? = null,
        actions: List<Pair<String, () -> Unit>> = emptyList()
    ) {
        dismissInRootModal()
        val pack = currentPack()
        val overlay = FrameLayout(context).apply {
            setBackgroundColor(0x99000000.toInt())
            isClickable = true
            isFocusable = true
            setOnClickListener { dismissInRootModal() }
        }
        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(16), dp(20), dp(16))
            background = ThemeEngine.card3D(context, pack, 16f, true)
            isClickable = true
            setOnClickListener { }
        }
        card.addView(TextView(context).apply {
            text = title
            textSize = 18f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(pack.textPrimary)
        }, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(10) })
        if (!message.isNullOrBlank()) {
            card.addView(TextView(context).apply {
                text = message
                textSize = 14f
                setTextColor(pack.textSecondary)
            }, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(12) })
        }
        if (content != null) {
            (content.parent as? ViewGroup)?.removeView(content)
            card.addView(content, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                content.layoutParams?.height
                    ?.takeIf { it > 0 }
                    ?: LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(12) })
        }
        if (actions.isNotEmpty()) {
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.END
            }
            actions.forEachIndexed { index, (label, action) ->
                val button = Button(context).apply {
                    text = label
                    isAllCaps = false
                    textSize = 12f
                    minHeight = dp(48)
                    setPadding(dp(8), 0, dp(8), 0)
                    if (index == 0) {
                        background = ThemeEngine.accentButton3D(context, pack, 10f)
                        setTextColor(Color.WHITE)
                    } else {
                        background = ThemeEngine.card3D(context, pack, 10f)
                        setTextColor(pack.textPrimary)
                    }
                    setOnClickListener {
                        dismissInRootModal()
                        action()
                    }
                }
                row.addView(button, LinearLayout.LayoutParams(0, dp(48), 1f).apply {
                    if (index > 0) marginStart = dp(6)
                })
            }
            card.addView(row)
        }
        val maxWidth = (context.resources.displayMetrics.widthPixels - dp(32))
            .coerceAtLeast(dp(280))
            .coerceAtMost(dp(560))
        overlay.addView(
            card,
            FrameLayout.LayoutParams(maxWidth, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER)
        )
        rootKokpitFrame.addView(
            overlay,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        )
        overlay.bringToFront()
        activeInRootModal = overlay
    }

    private fun showInRootListPicker(title: String, items: List<String>, onSelect: (Int) -> Unit) {
        val pack = currentPack()
        val list = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        items.forEachIndexed { index, label ->
            list.addView(TextView(context).apply {
                text = label
                textSize = 15f
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(14), dp(12), dp(14), dp(12))
                minHeight = dp(52)
                setTextColor(pack.textPrimary)
                background = ThemeEngine.roundedBox(context, pack.inputBg, pack.cardBorder, 8f)
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    dismissInRootModal()
                    onSelect(index)
                }
            }, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(6) })
        }
        val scroll = ScrollView(context).apply {
            isFillViewport = true
            addView(list)
        }
        val availableHeight = (context.resources.displayMetrics.heightPixels - dp(200))
            .coerceAtLeast(dp(52))
        val requestedHeight = (items.size * dp(58))
            .coerceAtMost(dp(400))
            .coerceAtMost(availableHeight)
        scroll.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            requestedHeight.coerceAtLeast(dp(52))
        )
        showInRootDialog(title, content = scroll)
    }

    private fun showInRootConfirmDialog(
        title: String,
        message: String,
        positiveLabel: String,
        onConfirm: () -> Unit,
        negativeLabel: String = "İptal"
    ) {
        showInRootDialog(title, message, actions = listOf(
            positiveLabel to onConfirm,
            negativeLabel to {}
        ))
    }

    private fun setWorkspaceSidebarVisible(visible: Boolean) {
        val v = if (visible) View.VISIBLE else View.GONE
        sidebarContainer.visibility = v
        sidebarDivider.visibility = v
    }

    private fun applyPreviewRounding(rounded: Boolean) {
        if (rounded) {
            val radiusPx = 14f * context.resources.displayMetrics.density
            tvPreviewFrame.outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    outline.setRoundRect(0, 0, view.width, view.height, radiusPx)
                }
            }
            tvPreviewFrame.clipToOutline = true
        } else {
            tvPreviewFrame.clipToOutline = false
        }
    }

    private fun makeManosControlDrawable(stripeColor: Int, pack: ThemeEngine.ThemePack): Drawable {
        val r = 12f * context.resources.displayMetrics.density
        val bg = GradientDrawable().apply {
            setColor(pack.cardBg)
            cornerRadius = r
            setStroke(dp(1), pack.cardBorder)
        }
        val stripe = GradientDrawable().apply {
            setColor(stripeColor)
            cornerRadius = 4f * context.resources.displayMetrics.density
        }
        val layer = LayerDrawable(arrayOf(bg, stripe))
        layer.setLayerWidth(1, dp(4))
        layer.setLayerGravity(1, Gravity.START or Gravity.FILL_VERTICAL)
        layer.setLayerInsetStart(1, dp(5))
        layer.setLayerInsetTop(1, dp(7))
        layer.setLayerInsetBottom(1, dp(7))
        return layer
    }

    private fun makeGradientRect(
        startColor: Int,
        endColor: Int,
        radiusDp: Float,
        strokeColor: Int = Color.TRANSPARENT,
        strokeDp: Int = 0
    ): GradientDrawable = GradientDrawable(
        GradientDrawable.Orientation.TL_BR,
        intArrayOf(startColor, endColor)
    ).apply {
        cornerRadius = radiusDp * context.resources.displayMetrics.density
        if (strokeDp > 0) setStroke(dp(strokeDp), strokeColor)
    }

    private fun makeCircleDrawable(fillColor: Int, strokeColor: Int = Color.TRANSPARENT, strokeDp: Int = 0): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(fillColor)
            if (strokeDp > 0) setStroke(dp(strokeDp), strokeColor)
        }

    fun setup() {
        carKeyboard = CarKeyboardView(context)
        keyboardContainer.removeAllViews()
        keyboardContainer.addView(carKeyboard)
        carKeyboard.onVisibilityChanged = { visible ->
            if (isFullscreen) {
                if (visible) hideFullscreenHud() else showFullscreenHud()
            }
        }

        txtXtreamListHeader = TextView(context).apply {
            text = "🔑 Kayıtlı Xtream IPTV Hesapları (IPTV Oynatıcı)"
            textSize = 13f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setPadding(4, dp(16), 4, dp(8))
        }
        xtreamAccountsContainer = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        secXtreamBox.addView(txtXtreamListHeader)
        secXtreamBox.addView(xtreamAccountsContainer)

        playerView.useController = false
        gridFilms.setFriction(ViewConfiguration.getScrollFriction() * 0.8f)
        gridSeries.setFriction(ViewConfiguration.getScrollFriction() * 0.8f)
        filmPlayerView.useController = true
        filmPlayerView.controllerShowTimeoutMs = 3200
        filmPlayerView.controllerAutoShow = true
        filmPlayerView.setControllerVisibilityListener(
            PlayerView.ControllerVisibilityListener { visibility ->
                filmTopOverlay.visibility = visibility
            }
        )

        allRadios.clear()
        allRadios.addAll(RadioCatalog.defaultStations())
        applyPreviewRounding(true)

        setupCarMediaSession()
        setupTvGestures()
        setupWebView()
        licenseManager.syncServerTimeAsync()
        setupVolumeControls()
        setupListeners()
        setupMirrorSurface()

        loadProfileState()
        loadCachedSharedMediaCatalog()
        refreshSharedMediaCatalog()
        applyTheme()
        refreshVersionUi()
        mainHandler.post(tickerRunnable)
        ensureNotificationPermissionAndSync()
        checkAuthAndStart()

        lastRemoteConfigRefreshMs = SystemClock.elapsedRealtime()
        refreshRemoteConfig()

        mainHandler.postDelayed({
            AnnouncementManager.checkAnnouncement(
                context = context,
                manualOpen = false,
                isPhoneDevice = isPhoneDevice
            ) { unread ->
                hasUnreadAnnouncement = unread
                updateNotificationButtonStyle()
            }
        }, 1800)

        mainHandler.postDelayed({
            UpdateManager.checkForUpdate(context, manualCheck = false, isPhoneDevice = isPhoneDevice)
        }, 3000)
    }

    private fun ensureNotificationPermissionAndSync() {
        BackgroundSyncWorker.schedule(context)
        if (Build.VERSION.SDK_INT >= 33) {
            val act = context as? Activity ?: return
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                ActivityCompat.requestPermissions(
                    act,
                    arrayOf(Manifest.permission.POST_NOTIFICATIONS),
                    709
                )
            }
        }
    }

    private fun updateNotificationButtonStyle() {
        val pack = currentPack()
        if (hasUnreadAnnouncement) {
            btnNotificationsHome.text = "🔔•"
            btnNotificationsHome.background = ThemeEngine.accentButton3D(context, pack, 10f)
            btnNotificationsHome.setTextColor(0xFFFFFFFF.toInt())
        } else {
            btnNotificationsHome.text = "🔔"
            styleCardBtn(btnNotificationsHome, pack)
        }
    }

    fun refreshNotificationState() {
        ensureNotificationPermissionAndSync()
        updateNotificationButtonStyle()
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
            panelGallery.visibility == View.VISIBLE -> playGalleryStep(1)
            panelWeb.visibility == View.VISIBLE -> executeWebMediaCommand("next")
            (panelFilms.visibility == View.VISIBLE || panelSeries.visibility == View.VISIBLE) &&
                filmPlayerContainer.visibility == View.VISIBLE -> {
                if (isSeriesPlayback) {
                    val episodes = selectedSeriesShow?.episodes.orEmpty().sortedWith(
                        compareBy<SeriesEpisode> { it.season }.thenBy { it.episode }
                    )
                    val nextIndex = episodes.indexOfFirst { it.item.url == currentFilmItem?.url } + 1
                    episodes.getOrNull(nextIndex)?.let { playFilmItem(it.item, isSeries = true) }
                    return
                }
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
            panelGallery.visibility == View.VISIBLE -> playGalleryStep(-1)
            panelWeb.visibility == View.VISIBLE -> executeWebMediaCommand("previous")
            (panelFilms.visibility == View.VISIBLE || panelSeries.visibility == View.VISIBLE) &&
                filmPlayerContainer.visibility == View.VISIBLE -> {
                if (isSeriesPlayback) {
                    val episodes = selectedSeriesShow?.episodes.orEmpty().sortedWith(
                        compareBy<SeriesEpisode> { it.season }.thenBy { it.episode }
                    )
                    val previousIndex = episodes.indexOfFirst { it.item.url == currentFilmItem?.url } - 1
                    episodes.getOrNull(previousIndex)?.let { playFilmItem(it.item, isSeries = true) }
                    return
                }
                filmPlayer?.let { p -> p.seekTo((p.currentPosition - 15_000L).coerceAtLeast(0L)) }
            }
        }
    }

    private fun handleHardwareMediaPlay() {
        when {
            panelTv.visibility == View.VISIBLE -> {
                exoPlayer?.play(); btnPlayPauseTv.text = "⏸"
                val prefix = if (isIptvActiveMode) "IPTV" else "Canlı TV"
                currentPlayingChannel?.let { carMediaSession?.updatePlayback(true, it.name, "$prefix • ${it.group}") }
            }
            panelRadio.visibility == View.VISIBLE -> {
                radioPlayer?.play(); btnRadioPlayPause.text = "⏸"
                radioWaveView.setPlaying(true)
                txtRadioStatus.text = "• CANLI YAYIN • ${(currentRadioItem?.group ?: "RADYOLAR").uppercase(Locale("tr"))}"
                currentRadioItem?.let { carMediaSession?.updatePlayback(true, it.name, "Radyo • ${it.group}") }
            }
            panelGallery.visibility == View.VISIBLE -> {
                galleryPlayer?.play()
                currentGalleryItem?.let {
                    carMediaSession?.updatePlayback(true, it.title, "Galeri")
                }
            }
            panelWeb.visibility == View.VISIBLE -> {
                executeWebMediaCommand("play")
            }
            (panelFilms.visibility == View.VISIBLE || panelSeries.visibility == View.VISIBLE) &&
                filmPlayerContainer.visibility == View.VISIBLE -> {
                filmPlayer?.play()
                currentFilmItem?.let {
                    carMediaSession?.updatePlayback(true, it.name, "${if (isSeriesPlayback) "Diziler" else "Sinema"} • ${it.group}")
                }
            }
        }
    }

    private fun handleHardwareMediaPause() {
        when {
            panelTv.visibility == View.VISIBLE -> {
                exoPlayer?.pause(); btnPlayPauseTv.text = "▶"
                val prefix = if (isIptvActiveMode) "IPTV" else "Canlı TV"
                currentPlayingChannel?.let { carMediaSession?.updatePlayback(false, it.name, "$prefix • Duraklatıldı") }
            }
            panelRadio.visibility == View.VISIBLE -> {
                radioPlayer?.pause(); btnRadioPlayPause.text = "▶"
                radioWaveView.setPlaying(false)
                txtRadioStatus.text = "⏸ DURAKLATILDI"
                currentRadioItem?.let { carMediaSession?.updatePlayback(false, it.name, "Radyo • Duraklatıldı") }
            }
            panelGallery.visibility == View.VISIBLE -> {
                galleryPlayer?.pause()
                currentGalleryItem?.let {
                    carMediaSession?.updatePlayback(false, it.title, "Galeri • Duraklatıldı")
                }
            }
            panelWeb.visibility == View.VISIBLE -> {
                executeWebMediaCommand("pause")
            }
            (panelFilms.visibility == View.VISIBLE || panelSeries.visibility == View.VISIBLE) &&
                filmPlayerContainer.visibility == View.VISIBLE -> {
                filmPlayer?.pause()
                currentFilmItem?.let {
                    carMediaSession?.updatePlayback(false, it.name, "${if (isSeriesPlayback) "Diziler" else "Sinema"} • Duraklatıldı")
                }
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
            panelGallery.visibility == View.VISIBLE -> {
                if (galleryPlayer?.isPlaying == true) handleHardwareMediaPause() else handleHardwareMediaPlay()
            }
            panelWeb.visibility == View.VISIBLE -> {
                if (lastWebMediaPlaying == true) handleHardwareMediaPause() else handleHardwareMediaPlay()
            }
            (panelFilms.visibility == View.VISIBLE || panelSeries.visibility == View.VISIBLE) &&
                filmPlayerContainer.visibility == View.VISIBLE -> {
                if (filmPlayer?.isPlaying == true) handleHardwareMediaPause() else handleHardwareMediaPlay()
            }
        }
    }

    private fun executeWebMediaCommand(command: String) {
        if (activeWebAppId.isEmpty() || panelWeb.visibility != View.VISIBLE) return
        val script = """
            (function() {
                var media = Array.from(document.querySelectorAll('video,audio'));
                var active = media.find(function(item) { return !item.paused && !item.ended; }) || media[0];
                if ('$command' === 'play') {
                    if (active) { active.play().catch(function(){}); return true; }
                    var play = Array.from(document.querySelectorAll('button,[role=button]')).find(function(item) {
                        return /play|oynat/i.test((item.getAttribute('aria-label') || '') + ' ' + (item.getAttribute('title') || ''));
                    });
                    if (play) play.click();
                    return !!play;
                }
                if ('$command' === 'pause') {
                    if (active) { active.pause(); return true; }
                    var pause = Array.from(document.querySelectorAll('button,[role=button]')).find(function(item) {
                        return /pause|duraklat/i.test((item.getAttribute('aria-label') || '') + ' ' + (item.getAttribute('title') || ''));
                    });
                    if (pause) pause.click();
                    return !!pause;
                }
                var isNext = '$command' === 'next';
                var terms = isNext ? /next|sonraki|ileri|next episode/i : /previous|prev|önceki|geri/i;
                var button = Array.from(document.querySelectorAll('button,[role=button]')).find(function(item) {
                    return terms.test((item.getAttribute('aria-label') || '') + ' ' + (item.getAttribute('title') || '') + ' ' + (item.innerText || ''));
                });
                if (button) { button.click(); return true; }
                if (active && active.duration > 0) {
                    active.currentTime = Math.max(0, Math.min(active.duration, active.currentTime + (isNext ? 15 : -15)));
                    return true;
                }
                return false;
            })();
        """.trimIndent()
        webView.evaluateJavascript(script, null)
    }

    private fun refreshVersionUi() {
        val vName = UpdateManager.getCurrentVersionName(context)
        val vCode = UpdateManager.getCurrentVersionCode(context)
        txtUpdateVersionInfo.text = "Mevcut sürüm: v$vName (Yapı #$vCode)"
    }

    private fun setupTvGestures() {
        val gesture = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent): Boolean = true
            override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                if (!isFullscreen) {
                    toggleTvFullscreen(true)
                } else {
                    if (editChannelSearch.hasFocus()) editChannelSearch.clearFocus()
                    if (carKeyboard.visibility == View.VISIBLE) carKeyboard.hide()
                    if (tvFullscreenHud.visibility == View.VISIBLE || btnExitFullscreen.visibility == View.VISIBLE) {
                        hideFullscreenHud()
                    } else {
                        showFullscreenHud()
                    }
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
        val upper = appName.uppercase(Locale.getDefault())
        txtTvBrandTitle.text = if (isIptvActiveMode) "$upper  IPTV" else "$upper  TV"
        txtRadioBrandTitle.text = "$upper  RADYO"
        if (panelAuthGate.visibility == View.VISIBLE) {
            txtGateTitle.text = "🚗 $appName — Lisans ve Deneme"
        }
    }

    private fun performFullLogout() {
        stopAllBackgroundMedia(clearTvPlayback = true)
        licenseManager.logout()
        allChannels.clear(); filteredChannels.clear(); currentPlayingChannel = null
        allFilms.clear(); filteredFilms.clear()
        checkAuthAndStart()
        Toast.makeText(context, "Lisans hesabından çıkış yapıldı. Google Web oturumu korundu.", Toast.LENGTH_SHORT).show()
    }

    private fun checkAuthAndStart() {
        val email = licenseManager.getLoggedInEmail()
        val status = licenseManager.checkAccess(email)
        if (!isAccessAllowedDuringRevalidation(status)) {
            showAuthGate()
            return
        }
        if (gateReturnToSettings) {
            gateReturnToSettings = false
            panelAuthGate.visibility = View.GONE
            panelWorkspace.visibility = View.VISIBLE
            showSettingsPanel(4)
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

    private fun isAccessAllowedDuringRevalidation(status: LicenseManager.AccessStatus): Boolean =
        status.isAllowed

    private fun showAuthGate() {
        stopAllBackgroundMedia(clearTvPlayback = true)
        panelHomeGrid.visibility = View.GONE
        panelWorkspace.visibility = View.GONE
        panelAuthGate.visibility = View.VISIBLE
        txtGateTitle.text = "🔐 ${licenseManager.getAppName()} — Lisans ve Deneme"
        txtGateSubtitle.text = "Deneme süresi cihaz başına bir kez 24 saattir. Devam etmek için e-posta ve lisans anahtarınızı girin."
        btnGateSwitchEmail.text = if (gateReturnToSettings) "Ayarlar'a dön" else "E-posta adresini değiştir"
        gateLoginSection.visibility = View.VISIBLE
        authCardBox.post {
            val availableWidth = (panelAuthGate.width - dp(24)).coerceAtLeast(dp(1))
            authCardBox.layoutParams = authCardBox.layoutParams.apply {
                width = minOf(availableWidth, dp(560))
            }
        }
        checkGateRememberMe.isChecked = licenseManager.isRememberLoginEnabled()
        val savedEmail = licenseManager.getLoggedInEmail().orEmpty()
        if (editGateEmail.text.isNullOrBlank()) editGateEmail.setText(savedEmail)
    }

    private fun updateLicenseIndicators() {
        val status = licenseManager.checkAccess(licenseManager.getLoggedInEmail())
        val accessAllowed = isAccessAllowedDuringRevalidation(status)
        if (!accessAllowed && panelAuthGate.visibility != View.VISIBLE) {
            showAuthGate()
            return
        }
        if (accessAllowed && panelAuthGate.visibility == View.VISIBLE && !gateReturnToSettings) {
            checkAuthAndStart()
        }
        txtHomeLicenseBadge.text = when {
            status.planLabel == "Lisans sunucuda doğrulanıyor" -> "◌ Lisans doğrulanıyor"
            status.isAdmin -> "🛡 Yönetici"
            status.isLicensed && status.isUnlimited -> "✓ Sınırsız"
            status.isLicensed -> "⏳ ${licenseManager.formatLicenseCountdown(status.remainingLicenseMs)}"
            else -> "⏳ ${licenseManager.formatCountdown(status.remainingTrialMs)}"
        }
        if (panelSettings.visibility == View.VISIBLE && secLicense.visibility == View.VISIBLE) {
            txtLicStatusTitle.text = status.planLabel
            txtLicDeviceId.text = "Cihaz Kimliği: ${status.deviceId}"
            txtLicCountdown.text = when {
                status.planLabel == "Lisans sunucuda doğrulanıyor" -> "LİSANS DOĞRULANIYOR"
                status.isAdmin -> "YÖNETİCİ"
                status.isLicensed && status.isUnlimited -> "SINIRSIZ AKTİF"
                status.isLicensed -> licenseManager.formatLicenseCountdown(status.remainingLicenseMs)
                else -> licenseManager.formatCountdown(status.remainingTrialMs)
            }
        }
        txtAccountEmail.text = licenseManager.getLoggedInEmail()
            ?.let { "👤 $it" }
            ?: "👤 Lisans hesabı bağlı değil"
        if (editLicenseEmail.text.isNullOrBlank()) {
            licenseManager.getLoggedInEmail()?.let { editLicenseEmail.setText(it) }
        }
    }
    // =========================================================
    // WEBVIEW, GPS KADRAN İZNİ, MAÇKOLİK DÜZELTMESİ & TAM EKRAN
    // =========================================================
    private fun ensureLocationPermissionForKokpit() {
        val act = context as? Activity ?: return
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION)
            != PackageManager.PERMISSION_GRANTED
        ) {
            ActivityCompat.requestPermissions(
                act,
                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION),
                707
            )
        }
    }

    private fun setupWebView() {
        webView.setBackgroundColor(Color.BLACK)
        webView.setOnTouchListener { _, event ->
            if (event.actionMasked == MotionEvent.ACTION_DOWN) showWebControls()
            false
        }
        webView.settings.javaScriptEnabled = true
        webView.settings.domStorageEnabled = true
        webView.settings.databaseEnabled = true
        webView.settings.setGeolocationEnabled(true)
        webView.settings.mediaPlaybackRequiresUserGesture = false
        webView.settings.useWideViewPort = true
        webView.settings.loadWithOverviewMode = true
        webView.settings.javaScriptCanOpenWindowsAutomatically = true
        webView.settings.setSupportMultipleWindows(true)
        webView.settings.allowContentAccess = true
        webView.settings.allowFileAccess = true
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            webView.settings.mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
        }
        mobileStreamingUserAgent = webView.settings.userAgentString
            .replace("; wv", "")
            .replace("Version/4.0 ", "")
        webView.settings.userAgentString = mobileStreamingUserAgent
        createWebControlsBar()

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

            override fun onPageCommitVisible(view: WebView?, url: String?) {
                super.onPageCommitVisible(view, url)
                if (view === webView && panelWeb.visibility == View.VISIBLE) {
                    webView.visibility = View.VISIBLE
                }
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                if (view === webView && panelWeb.visibility == View.VISIBLE) {
                    webView.visibility = View.VISIBLE
                }
                val u = url?.lowercase(Locale.ROOT) ?: ""
                if (u.contains("mackolik")) {
                    injectMackolikFix()
                }
                if (activeWebSupportsCredentials && activeWebAppKey.isNotEmpty()) {
                    scheduleAutoFillCredentials(activeWebAppKey)
                }
                if (activeWebAppId.isNotEmpty()) {
                    lastWebMediaPlaying = null
                    mainHandler.removeCallbacks(webMediaPollRunnable)
                    mainHandler.post(webMediaPollRunnable)
                }
            }

            override fun onReceivedError(
                view: WebView?,
                request: WebResourceRequest?,
                error: WebResourceError?
            ) {
                super.onReceivedError(view, request, error)
                if (view === webView && panelWeb.visibility == View.VISIBLE) {
                    webView.visibility = View.VISIBLE
                }
            }
        }
        webView.webChromeClient = object : WebChromeClient() {
            override fun onCreateWindow(
                view: WebView?,
                isDialog: Boolean,
                isUserGesture: Boolean,
                resultMsg: android.os.Message?
            ): Boolean {
                val result = resultMsg ?: return false
                val popup = WebView(context)
                popup.settings.javaScriptEnabled = true
                popup.webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(
                        view: WebView?,
                        request: WebResourceRequest?
                    ): Boolean {
                        val url = request?.url?.toString() ?: return false
                        webView.loadUrl(url)
                        popup.post { popup.destroy() }
                        return true
                    }

                    @Deprecated("Deprecated in Java")
                    override fun shouldOverrideUrlLoading(view: WebView?, url: String?): Boolean {
                        if (url.isNullOrBlank()) return false
                        webView.loadUrl(url)
                        popup.post { popup.destroy() }
                        return true
                    }
                }
                (result.obj as? WebView.WebViewTransport)?.webView = popup
                result.sendToTarget()
                return true
            }

            override fun onGeolocationPermissionsShowPrompt(
                origin: String?,
                callback: GeolocationPermissions.Callback?
            ) {
                callback?.invoke(origin, true, false)
            }

            override fun onPermissionRequest(request: PermissionRequest?) {
                val drmPermission = PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID
                if (request != null && request.resources.contains(drmPermission)) {
                    request.grant(arrayOf(drmPermission))
                } else {
                    request?.deny()
                }
            }

            override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
                if (view == null) return
                if (customWebView != null) { callback?.onCustomViewHidden(); return }
                customWebView = view
                customWebCallback = callback
                webFullscreenSidebarWasVisible = sidebarContainer.visibility == View.VISIBLE
                webFullscreenTopBarWasVisible = workspaceTopBar.visibility == View.VISIBLE
                carKeyboard.hide()
                workspaceTopBar.visibility = View.GONE
                topBarDivider.visibility = View.GONE
                setWorkspaceSidebarVisible(false)
                fullscreenWebContainer.removeAllViews()
                val videoContainer = object : FrameLayout(context) {
                    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
                        if (event.actionMasked == MotionEvent.ACTION_DOWN) showWebControls()
                        return super.dispatchTouchEvent(event)
                    }
                }
                videoContainer.addView(
                    view,
                    FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT,
                        FrameLayout.LayoutParams.MATCH_PARENT
                    )
                )
                fullscreenWebContainer.addView(
                    videoContainer,
                    FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
                )
                attachWebControls(fullscreenWebContainer)
                setSystemBarsHidden(true)
                fullscreenWebContainer.visibility = View.VISIBLE
                showWebControls()
            }
            override fun onHideCustomView() { exitWebFullscreen() }
        }
    }

    private var mobileStreamingUserAgent = ""

    private fun createWebControlsBar() {
        val bar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(6), dp(5), dp(6), dp(5))
            elevation = dp(10).toFloat()
            isClickable = false
            isFocusable = false
        }
        val controls = listOf(
            Triple("‹", "Back") {
                if (customWebView != null) exitWebFullscreen()
                else if (webView.canGoBack()) webView.goBack()
                else showHomeGrid()
            },
            Triple("⌂", "Home") { showHomeGrid() },
            Triple("⛶", "Fullscreen") { toggleWebFullscreen() },
            Triple("⌨", "Keyboard") {
                if (carKeyboard.visibility == View.VISIBLE) carKeyboard.hide()
                else carKeyboard.showForWebView(webView)
            },
            Triple("🔊", "Volume") {
                webBottomMediaBar.visibility =
                    if (webBottomMediaBar.visibility == View.VISIBLE) View.GONE else View.VISIBLE
                syncVolumeUi()
            },
            Triple("🔑", "Credentials") {
                if (activeWebSupportsCredentials && activeWebAppKey.isNotEmpty()) {
                    showCredentialsDialog(activeWebAppKey)
                }
            }
        )
        controls.forEach { (icon, description, action) ->
            val button = TextView(context).apply {
                text = icon
                contentDescription = description
                textSize = if (description == "Volume" || description == "Credentials") 18f else 23f
                gravity = Gravity.CENTER
                isClickable = true
                isFocusable = true
                tag = floatArrayOf(0f, 0f, 0f, 0f, 0f)
                setOnClickListener {
                    mainHandler.removeCallbacks(hideWebControlsRunnable)
                    action()
                    if (panelWeb.visibility == View.VISIBLE) showWebControls()
                }
            }
            button.setOnTouchListener { view, event ->
                val state = view.tag as FloatArray
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        state[0] = event.rawX
                        state[1] = event.rawY
                        state[2] = webControlsBar?.left?.toFloat() ?: 0f
                        state[3] = webControlsBar?.top?.toFloat() ?: 0f
                        state[4] = 0f
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = event.rawX - state[0]
                        val dy = event.rawY - state[1]
                        val slop = ViewConfiguration.get(context).scaledTouchSlop
                        if (state[4] == 0f &&
                            (kotlin.math.abs(dx) > slop.toFloat() || kotlin.math.abs(dy) > slop.toFloat())
                        ) {
                            state[4] = 1f
                        }
                        if (state[4] == 1f) {
                            val activeBar = webControlsBar
                            val parent = activeBar?.parent as? FrameLayout
                            if (activeBar != null && parent != null) {
                                val params = activeBar.layoutParams as FrameLayout.LayoutParams
                                params.gravity = Gravity.TOP or Gravity.LEFT
                                params.leftMargin = (state[2] + dx).toInt()
                                    .coerceIn(0, (parent.width - activeBar.width).coerceAtLeast(0))
                                params.topMargin = (state[3] + dy).toInt()
                                    .coerceIn(0, (parent.height - activeBar.height).coerceAtLeast(0))
                                activeBar.layoutParams = params
                            }
                            return@setOnTouchListener true
                        }
                    }
                    MotionEvent.ACTION_UP -> if (state[4] == 1f) {
                        state[4] = 0f
                        showWebControls()
                        return@setOnTouchListener true
                    }
                    MotionEvent.ACTION_CANCEL -> state[4] = 0f
                }
                false
            }
            bar.addView(
                button,
                LinearLayout.LayoutParams(dp(44), dp(40)).apply {
                    marginStart = dp(3)
                    marginEnd = dp(3)
                }
            )
        }
        webControlsBar = bar
        styleWebControls()
        attachWebControls(webContentContainer)
        mainHandler.removeCallbacks(hideWebControlsRunnable)
    }

    private fun styleWebControls() {
        val pack = currentPack()
        webControlsBar?.apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(26).toFloat()
                setColor(pack.topBarBg)
                setStroke(dp(1), pack.accent)
            }
            for (index in 0 until childCount) {
                getChildAt(index).apply {
                    setBackground(ThemeEngine.accentButton3D(context, pack, 20f))
                    (this as? TextView)?.setTextColor(Color.WHITE)
                    if (contentDescription == "Credentials") {
                        visibility = if (activeWebSupportsCredentials) View.VISIBLE else View.GONE
                    }
                }
            }
        }
    }

    private fun attachWebControls(container: FrameLayout) {
        val bar = webControlsBar ?: return
        container.isClickable = false
        container.isFocusable = false
        (bar.parent as? ViewGroup)?.removeView(bar)
        webControlsHandle?.let { (it.parent as? ViewGroup)?.removeView(it) }
        val handle = webControlsHandle ?: TextView(context).apply {
            text = "⋯"
            textSize = 18f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            alpha = 0.6f
            background = GradientDrawable().apply {
                cornerRadius = dp(18).toFloat()
                setColor(0x88000000.toInt())
            }
            isClickable = true
            isFocusable = true
            setOnClickListener { showWebControls() }
        }.also { webControlsHandle = it }
        container.addView(
            bar,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            ).apply {
                bottomMargin = dp(18)
            }
        )
        container.addView(
            handle,
            FrameLayout.LayoutParams(dp(24), dp(36), Gravity.END or Gravity.CENTER_VERTICAL).apply {
                rightMargin = dp(4)
            }
        )
        handle.visibility = View.GONE
        bar.bringToFront()
    }

    private fun showWebControls() {
        val bar = webControlsBar ?: return
        mainHandler.removeCallbacks(hideWebControlsRunnable)
        bar.animate().cancel()
        bar.visibility = View.VISIBLE
        bar.alpha = 1f
        webControlsHandle?.visibility = View.GONE
        bar.animate().alpha(1f).setDuration(160L).start()
        mainHandler.postDelayed(hideWebControlsRunnable, 3_500L)
    }

    private fun hideWebControls() {
        mainHandler.removeCallbacks(hideWebControlsRunnable)
        webControlsBar?.apply {
            animate().cancel()
            alpha = 0f
            visibility = View.GONE
        }
    }

    private fun injectMackolikFix() {
        val js = """
            (function() {
                function cleanBanner() {
                    var all = document.querySelectorAll('div, section, aside, footer, p');
                    for (var i = 0; i < all.length; i++) {
                        var el = all[i];
                        var txt = (el.innerText || '').toLowerCase();
                        if (txt.indexOf('ad or script blocking') !== -1 || txt.indexOf('interfering with this page') !== -1) {
                            var target = el;
                            while (target.parentElement && target.parentElement !== document.body && target.parentElement.innerText.length < 360) {
                                target = target.parentElement;
                            }
                            target.style.display = 'none';
                        }
                    }
                }
                cleanBanner();
                setTimeout(cleanBanner, 900);
                setTimeout(cleanBanner, 2200);
            })();
        """.trimIndent()
        webView.evaluateJavascript(js, null)
    }

    private fun toggleWebImmersive(immersive: Boolean) {
        if (immersive == isWebImmersive) {
            if (immersive) showWebControls()
            return
        }
        if (immersive) {
            webImmersiveSidebarWasVisible = sidebarContainer.visibility == View.VISIBLE
            webImmersiveTopBarWasVisible = workspaceTopBar.visibility == View.VISIBLE
            webImmersiveBrowserBarWasVisible = browserBar.visibility == View.VISIBLE
            webImmersiveBottomBarWasVisible = webBottomMediaBar.visibility == View.VISIBLE
        }
        isWebImmersive = immersive
        webView.evaluateJavascript(
            if (immersive) {
                "(function(){var v=Array.from(document.querySelectorAll('video')).find(function(x){return !x.paused&&!x.ended;})||document.querySelector('video');if(v&&v.requestFullscreen){try{var p=v.requestFullscreen();if(p&&p.catch)p.catch(function(){});}catch(e){}}})()"
            } else {
                "(function(){if(document.fullscreenElement&&document.exitFullscreen){try{var p=document.exitFullscreen();if(p&&p.catch)p.catch(function(){});}catch(e){}}})()"
            },
            null
        )
        if (immersive) {
            workspaceTopBar.visibility = View.GONE
            topBarDivider.visibility = View.GONE
            setWorkspaceSidebarVisible(false)
            browserBar.visibility = View.GONE
            webBottomMediaBar.visibility = View.GONE
            showWebControls()
        } else {
            workspaceTopBar.visibility = if (webImmersiveTopBarWasVisible) View.VISIBLE else View.GONE
            topBarDivider.visibility = if (webImmersiveTopBarWasVisible) View.VISIBLE else View.GONE
            browserBar.visibility = if (webImmersiveBrowserBarWasVisible) View.VISIBLE else View.GONE
            webBottomMediaBar.visibility = if (webImmersiveBottomBarWasVisible) View.VISIBLE else View.GONE
            setWorkspaceSidebarVisible(webImmersiveSidebarWasVisible)
        }
        setSystemBarsHidden(immersive)
    }

    private fun toggleWebFullscreen() {
        when {
            customWebView != null -> exitWebFullscreen()
            isWebImmersive -> toggleWebImmersive(false)
            else -> toggleWebImmersive(true)
        }
    }

    private fun exitWebFullscreen() {
        if (customWebView == null) return
        val callback = customWebCallback
        customWebView = null
        customWebCallback = null
        fullscreenWebContainer.removeAllViews()
        fullscreenWebContainer.visibility = View.GONE
        attachWebControls(webContentContainer)
        if (webFullscreenTopBarWasVisible && !isWebImmersive) {
            workspaceTopBar.visibility = View.VISIBLE
            topBarDivider.visibility = View.VISIBLE
        }
        if (webFullscreenSidebarWasVisible && !isWebImmersive) setWorkspaceSidebarVisible(true)
        setSystemBarsHidden(isWebImmersive)
        callback?.onCustomViewHidden()
        if (panelWeb.visibility == View.VISIBLE) showWebControls()
    }

    private fun setSystemBarsHidden(hidden: Boolean) {
        val activity = context as? Activity ?: return
        val controller = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
        if (hidden) {
            controller.hide(WindowInsetsCompat.Type.systemBars())
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    private fun readSavedCred(prefs: SharedPreferences, appKey: String, field: String): String {
        val v = prefs.getString("cred_${appKey}_$field", "") ?: ""
        if (v.isNotEmpty()) return v
        if (appKey == "hbomax") {
            return prefs.getString("cred_blutv_$field", "") ?: ""
        }
        return ""
    }

    private fun showCredentialsDialog(appKey: String) {
        val label = allAppDefinitions[appKey]?.title ?: appKey
        val prefs = getProfilePrefs()
        val box = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(4), dp(4), dp(4), dp(4))
        }
        val etUser = EditText(context).apply {
            hint = "$label E-posta / Telefon / Kullanıcı Adı"
            setText(readSavedCred(prefs, appKey, "user"))
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
            styleInput(this, currentPack())
            setOnClickListener { carKeyboard.showForEditText(this) }
        }
        val etPass = EditText(context).apply {
            hint = "$label Şifre"
            setText(readSavedCred(prefs, appKey, "pass"))
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            styleInput(this, currentPack())
            setOnClickListener { carKeyboard.showForEditText(this) }
        }
        box.addView(etUser, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(8) })
        box.addView(etPass)
        showInRootDialog(
            "🔑 $label — Beni Hatırla",
            "Bilgileriniz sadece aktif Gmail profilinize (${licenseManager.getLoggedInEmail()}) kaydedilir; diğer kullanıcılar göremez.",
            content = box,
            actions = listOf(
                "Kaydet ve Doldur" to {
                prefs.edit()
                    .putString("cred_${appKey}_user", etUser.text.toString().trim())
                    .putString("cred_${appKey}_pass", etPass.text.toString())
                    .apply()
                scheduleAutoFillCredentials(appKey)
                Toast.makeText(context, "$label bilgileri profilinize kaydedildi.", Toast.LENGTH_SHORT).show()
                },
                "Bilgileri Sil" to {
                prefs.edit().remove("cred_${appKey}_user").remove("cred_${appKey}_pass").apply()
                Toast.makeText(context, "$label kayıtlı bilgileri silindi.", Toast.LENGTH_SHORT).show()
                },
                "İptal" to {}
            )
        )
    }

    private fun scheduleAutoFillCredentials(appKey: String) {
        for (delayMs in listOf(200L, 1000L, 2200L)) {
            mainHandler.postDelayed({
                if (panelWeb.visibility == View.VISIBLE && activeWebAppKey == appKey) {
                    tryAutoFillSavedCredentials(appKey)
                }
            }, delayMs)
        }
    }

    private fun tryAutoFillSavedCredentials(appKey: String) {
        val prefs = getProfilePrefs()
        val user = readSavedCred(prefs, appKey, "user")
        val pass = readSavedCred(prefs, appKey, "pass")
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
    // TÜM EKRANLARDA SENKRON MEDYA SES KONTROLÜ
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
        btnFilmMute.text = icon; btnRadioMute.text = icon; btnToggleWebVol.text = icon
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
        checkGateRememberMe.setOnCheckedChangeListener { _, checked ->
            licenseManager.setRememberLoginEnabled(checked)
        }
        checkLicenseRememberMe.setOnCheckedChangeListener { _, checked ->
            licenseManager.setRememberLoginEnabled(checked)
        }
        btnGateActivate.setOnClickListener {
            val mail = editGateEmail.text.toString().trim()
            if (!mail.contains("@")) {
                Toast.makeText(context, "E-posta adresinizi girin.", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            licenseManager.setLoggedInEmail(mail, checkGateRememberMe.isChecked)
            btnGateActivate.isEnabled = false
            licenseManager.activateLicenseAsync(editGatePassword.text.toString(), mail) { ok, msg ->
                mainHandler.post {
                    btnGateActivate.isEnabled = true
                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                    if (ok) {
                        editGatePassword.text.clear()
                        gateReturnToSettings = false
                        checkAuthAndStart()
                    }
                }
            }
        }
        btnGateSwitchEmail.setOnClickListener {
            if (gateReturnToSettings &&
                isAccessAllowedDuringRevalidation(licenseManager.checkAccess(licenseManager.getLoggedInEmail()))
            ) {
                gateReturnToSettings = false
                panelAuthGate.visibility = View.GONE
                panelWorkspace.visibility = View.VISIBLE
                showSettingsPanel(4)
            } else {
                editGateEmail.text.clear()
                editGatePassword.text.clear()
            }
        }

        btnNotificationsHome.setOnClickListener {
            AnnouncementManager.checkAnnouncement(
                context = context,
                manualOpen = true,
                isPhoneDevice = isPhoneDevice
            ) { unread ->
                hasUnreadAnnouncement = unread
                updateNotificationButtonStyle()
            }
        }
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
        homeGridScroll.addOnLayoutChangeListener { _, left, top, right, bottom, _, _, _, _ ->
            val width = right - left
            val height = bottom - top
            if (width > 0 && height > 0 && (width != lastHomeGridWidth || height != lastHomeGridHeight)) {
                lastHomeGridWidth = width
                lastHomeGridHeight = height
                renderHomeGrid()
            }
        }
        panelSettings.addOnLayoutChangeListener { _, left, _, right, _, _, _, _, _ ->
            if (right - left > 0) applyResponsiveSettingsLayout()
        }

        btnGlobalHome.setOnClickListener { showHomeGrid() }
        btnGlobalBack.setOnClickListener { handleGlobalBack() }
        for (homeButton in listOf(
            btnSettingsHome,
            btnMirrorHome,
            btnGalleryHome,
            btnGalleryHomeFullscreen,
            btnFilmHome,
            btnFilmPlayerHome,
            btnSeriesHome,
            btnTvHome,
            btnTvHomeFullscreen,
            btnRadioHome
        )) {
            homeButton.setOnClickListener { showHomeGrid() }
        }
        btnToggleSidebar.setOnClickListener {
            setWorkspaceSidebarVisible(sidebarContainer.visibility != View.VISIBLE)
        }
        btnToggleWebVol.setOnClickListener {
            webBottomMediaBar.visibility = if (webBottomMediaBar.visibility == View.VISIBLE) View.GONE else View.VISIBLE
            syncVolumeUi()
        }
        btnToggleWebFull.setOnClickListener {
            toggleWebFullscreen()
        }
        btnWebCredentials.setOnClickListener {
            if (activeWebSupportsCredentials && activeWebAppKey.isNotEmpty()) {
                showCredentialsDialog(activeWebAppKey)
            }
        }
        btnGlobalKeyboard.setOnClickListener {
            if (carKeyboard.visibility == View.VISIBLE) carKeyboard.hide()
            else if (panelWeb.visibility == View.VISIBLE) carKeyboard.showForWebView(webView)
            else if (panelTv.visibility == View.VISIBLE) carKeyboard.showForEditText(editChannelSearch)
            else if (panelFilms.visibility == View.VISIBLE) carKeyboard.showForEditText(editFilmSearch)
            else if (panelSeries.visibility == View.VISIBLE) carKeyboard.showForEditText(editSeriesSearch)
            else if (panelRadio.visibility == View.VISIBLE) carKeyboard.showForEditText(editRadioSearch)
            else if (panelGallery.visibility == View.VISIBLE) carKeyboard.showForEditText(editGallerySearch)
            else {
                val focused = rootView.findFocus() as? EditText
                if (focused != null) carKeyboard.showForEditText(focused) else carKeyboard.showForWebView(webView)
            }
        }

        btnQuickAddIptv.setOnClickListener {
            openSettingsWithTab(if (isIptvActiveMode) 1 else 0)
        }
        btnToggleChannelList.setOnClickListener {
            isChannelListVisible = !isChannelListVisible
            channelListPanel.visibility = if (isChannelListVisible) View.VISIBLE else View.GONE
            btnToggleChannelList.text = if (isChannelListVisible) "☰" else "▸"
        }
        btnTvQuickSearch.setOnClickListener {
            if (!isChannelListVisible) {
                isChannelListVisible = true
                channelListPanel.visibility = View.VISIBLE
                btnToggleChannelList.text = "☰"
            }
            editChannelSearch.requestFocus()
            if (!isPhoneDevice) {
                carKeyboard.showForEditText(editChannelSearch)
            } else {
                val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
                imm?.showSoftInput(editChannelSearch, InputMethodManager.SHOW_IMPLICIT)
            }
        }
        btnSearchKb.setOnClickListener { carKeyboard.showForEditText(editChannelSearch) }
        btnCategoryFilter.setOnClickListener { showCategoryPicker() }
        btnQualityMode.setOnClickListener { cycleQualityMode() }
        btnResizeMode.setOnClickListener {
            resizeModeState = (resizeModeState + 1) % 3
            applyResizeModeUi()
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

        btnFilmSearchKb.setOnClickListener { carKeyboard.showForEditText(editFilmSearch) }
        btnFilmCategory.setOnClickListener { showFilmCategoryPicker() }
        btnFilmRefresh.setOnClickListener { refreshSharedMediaCatalog(forceLists = true) }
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

        btnSeriesSearchKb.setOnClickListener { carKeyboard.showForEditText(editSeriesSearch) }
        btnSeriesRefresh.setOnClickListener {
            seriesBrowseLevel = SeriesBrowseLevel.SHOWS
            selectedSeriesShow = null
            selectedSeriesSeason = null
            renderSeriesGrid(editSeriesSearch.text.toString())
            refreshSharedMediaCatalog(forceLists = true)
        }
        btnSeriesBack.setOnClickListener { navigateBackSeriesFolder() }
        btnSeriesHome.setOnClickListener { showHomeGrid() }
        btnSeriesCategory.setOnClickListener { showSeriesCategoryPicker() }
        editSeriesSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                renderSeriesGrid(s?.toString() ?: "")
            }
            override fun afterTextChanged(s: Editable?) {}
        })
        gridSeries.setOnItemClickListener { _, _, pos, _ ->
            seriesGridItems.getOrNull(pos)?.let(::openSeriesEntry)
        }

        btnRadioSearchKb.setOnClickListener { carKeyboard.showForEditText(editRadioSearch) }
        btnRadioHome.setOnClickListener { showHomeGrid() }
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
        gridRadioStations.setOnItemClickListener { _, _, pos, _ -> playRadioAt(pos) }

        btnGalVideos.setOnClickListener { currentGalleryType = "video"; reloadGallery() }
        btnGalAudio.setOnClickListener { currentGalleryType = "audio"; reloadGallery() }
        btnGalImages.setOnClickListener { currentGalleryType = "image"; reloadGallery() }
        btnGalRefresh.setOnClickListener { requestGalleryData() }
        btnGallerySearchKeyboard.setOnClickListener { carKeyboard.showForEditText(editGallerySearch) }
        btnGalleryClearSearch.setOnClickListener { editGallerySearch.text.clear() }
        editGallerySearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                filterGallery(s?.toString().orEmpty())
            }
            override fun afterTextChanged(s: Editable?) {}
        })
        btnGalleryExitFullscreen.setOnClickListener { setGalleryFullscreen(false) }
        btnGalleryEnterFullscreen.setOnClickListener { setGalleryFullscreen(true) }
        btnGalleryResize.setOnClickListener { cycleGalleryResizeMode() }
        galleryPreviewFrame.setOnClickListener { toggleGalleryFullscreenControls() }
        galleryImageView.setOnClickListener { toggleGalleryFullscreenControls() }
        galleryPlayerView.setOnTouchListener { _, event ->
            if (event.actionMasked == MotionEvent.ACTION_UP) toggleGalleryFullscreenControls()
            false
        }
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
        tabPlayer.setOnClickListener { showSettingsTab(2) }
        tabThemes.setOnClickListener { showSettingsTab(3) }
        tabLicense.setOnClickListener { showSettingsTab(4) }
        tabGeneral.setOnClickListener { showSettingsTab(5) }
        tabHomeScreen.setOnClickListener { showSettingsTab(6) }
        btnOpenLicenseGate.setOnClickListener {
            gateReturnToSettings = true
            showAuthGate()
        }
        btnGridAuto.setOnClickListener { setHomeGridSizeMode("auto") }
        btnGridCompact.setOnClickListener { setHomeGridSizeMode("compact") }
        btnGridComfortable.setOnClickListener { setHomeGridSizeMode("comfortable") }

        btnTvStartPreview.setOnClickListener {
            tvStartFullscreen = false
            getProfilePrefs().edit().putBoolean("tv_start_fullscreen", false).apply()
            refreshPlayerPrefsUi()
            Toast.makeText(context, "Canlı TV artık önizleme + liste düzeniyle açılacak.", Toast.LENGTH_SHORT).show()
        }
        btnTvStartFull.setOnClickListener {
            tvStartFullscreen = true
            getProfilePrefs().edit().putBoolean("tv_start_fullscreen", true).apply()
            refreshPlayerPrefsUi()
            Toast.makeText(context, "Canlı TV artık doğrudan tam ekran açılacak.", Toast.LENGTH_SHORT).show()
        }
        btnTvAutoResumeToggle.setOnClickListener {
            tvAutoResumeLast = !tvAutoResumeLast
            getProfilePrefs().edit().putBoolean("tv_auto_resume_last", tvAutoResumeLast).apply()
            refreshPlayerPrefsUi()
        }
        btnKeepScreenOnToggle.setOnClickListener {
            keepScreenOnPref = !keepScreenOnPref
            getProfilePrefs().edit().putBoolean("keep_screen_on", keepScreenOnPref).apply()
            rootKokpitFrame.keepScreenOn = keepScreenOnPref
            refreshPlayerPrefsUi()
        }
        btnDefQualAuto.setOnClickListener { setDefaultQuality(0) }
        btnDefQual1080.setOnClickListener { setDefaultQuality(1080) }
        btnDefQual720.setOnClickListener { setDefaultQuality(720) }
        btnDefQual480.setOnClickListener { setDefaultQuality(480) }

        btnRefreshHealth.setOnClickListener {
            refreshSystemHealthUi()
            Toast.makeText(context, "Sistem sağlığı yenilendi.", Toast.LENGTH_SHORT).show()
        }
        btnFixHealthNotif.setOnClickListener { openAppNotificationSettings() }
        btnFixHealthBattery.setOnClickListener { openAppDetailsSettings() }
        btnClearCacheOnly.setOnClickListener { clearSafeCaches() }

        // M3U Listesi -> Yalnızca Canlı TV
        btnAddM3u.setOnClickListener {
            val name = editM3uName.text.toString().trim()
            val url = editM3uUrl.text.toString().trim()
            if (name.isNotEmpty() && url.isNotEmpty()) {
                playlists.add(PlaylistItem(name, url))
                savePlaylists()
                renderSettingsPlaylists()
                editM3uName.text.clear(); editM3uUrl.text.clear()
                Toast.makeText(context, "$name eklendi! Canlı TV'de hazır.", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(context, "Liste adı ve M3U adresini doldurun.", Toast.LENGTH_SHORT).show()
            }
        }

        // Xtream IPTV -> Yalnızca IPTV Oynatıcı
        btnAddXtream.setOnClickListener {
            val name = editXtreamName.text.toString().trim().ifEmpty { "Xtream IPTV" }
            var server = editXtreamServer.text.toString().trim()
            val user = editXtreamUser.text.toString().trim()
            val pass = editXtreamPass.text.toString().trim()
            if (server.isEmpty() || user.isEmpty() || pass.isEmpty()) {
                Toast.makeText(context, "Sunucu, kullanıcı adı ve şifre alanlarını doldurun.", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            if (!server.startsWith("http://", ignoreCase = true) && !server.startsWith("https://", ignoreCase = true)) {
                server = "http://$server"
            }
            server = server.trimEnd('/')
            val url = "$server/get.php?username=${Uri.encode(user)}&password=${Uri.encode(pass)}&type=m3u_plus&output=ts"
            xtreamPlaylists.add(PlaylistItem("🔑 $name", url))
            saveXtreamPlaylists()
            renderXtreamAccounts()
            editXtreamName.text.clear(); editXtreamServer.text.clear(); editXtreamUser.text.clear(); editXtreamPass.text.clear()
            Toast.makeText(context, "$name kaydedildi! IPTV Oynatıcı'dan izleyebilirsiniz.", Toast.LENGTH_LONG).show()
        }

        btnLicKb.setOnClickListener { carKeyboard.showForEditText(editLicenseKey) }
        btnActivateLicense.setOnClickListener {
            val mail = editLicenseEmail.text.toString().trim()
                .ifEmpty { licenseManager.getLoggedInEmail().orEmpty() }
            if (!mail.contains("@")) {
                Toast.makeText(context, "E-posta adresinizi girin.", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            licenseManager.setLoggedInEmail(mail, checkLicenseRememberMe.isChecked)
            btnActivateLicense.isEnabled = false
            licenseManager.activateLicenseAsync(editLicenseKey.text.toString(), mail) { ok, msg ->
                mainHandler.post {
                    btnActivateLicense.isEnabled = true
                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                    if (ok) {
                        editLicenseEmail.setText(mail)
                        editLicenseKey.text.clear()
                        checkAuthAndStart()
                        updateLicenseIndicators()
                        renderAdminKeys()
                    }
                }
            }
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
            btnAdminGenerateKey.isEnabled = false
            licenseManager.generateLicenseKeyAsync(
                target,
                selectedAdminPlan,
                editAdminNote.text.toString()
            ) { created ->
                mainHandler.post {
                    btnAdminGenerateKey.isEnabled = true
                    if (created == null) {
                        Toast.makeText(context, "Lisans anahtarı üretilemedi.", Toast.LENGTH_LONG).show()
                        return@post
                    }
                    copyToClipboard(created.key)
                    editAdminTargetEmail.text.clear(); editAdminNote.text.clear()
                    adminCurrentPage = 1; renderAdminKeys()
                    Toast.makeText(context, "Üretildi ve kopyalandı: ${created.key}", Toast.LENGTH_LONG).show()
                }
            }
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
            UpdateManager.checkForUpdate(context, manualCheck = true, isPhoneDevice = isPhoneDevice)
        }
        btnSetOrientAuto.setOnClickListener { saveAndApplyOrientation("auto") }
        btnSetOrientLand.setOnClickListener { saveAndApplyOrientation("landscape") }
        btnSetOrientPort.setOnClickListener { saveAndApplyOrientation("portrait") }
        btnSaveFilmM3u.setOnClickListener {
            val url = editFilmM3uUrl.text.toString().trim().ifEmpty { RadioCatalog.DEFAULT_FILM_M3U_URL }
            getProfilePrefs().edit().putString("film_m3u_url", url).apply()
            allFilms.clear()
            Toast.makeText(context, "Sinema M3U listesi kaydedildi!", Toast.LENGTH_SHORT).show()
        }
        btnGoogleSignIn.setOnClickListener {
            CookieManager.getInstance().setAcceptCookie(true)
            CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true)
            openAppById("chrome", targetUrl = "https://accounts.google.com/ServiceLogin")
        }
        btnSaveGlobalAppName.setOnClickListener {
            if (!licenseManager.isAdmin(licenseManager.getLoggedInEmail())) return@setOnClickListener
            val newName = editGlobalAppName.text.toString().trim()
            if (newName.isEmpty()) { Toast.makeText(context, "Geçerli bir uygulama adı girin.", Toast.LENGTH_SHORT).show(); return@setOnClickListener }
            if (licenseManager.setAppName(newName)) {
                refreshAppNameUi()
                licenseManager.pushAppNameToCloud(newName) { _, msg ->
                    mainHandler.post { Toast.makeText(context, msg, Toast.LENGTH_LONG).show() }
                }
            }
        }
        btnSaveRemoteSyncUrl.setOnClickListener {
            if (!licenseManager.isAdmin(licenseManager.getLoggedInEmail())) return@setOnClickListener
            licenseManager.setRemoteConfigUrl(editRemoteSyncUrl.text.toString())
            Toast.makeText(context, "Bulut senkronizasyon URL'si kaydedildi!", Toast.LENGTH_SHORT).show()
        }
        btnSaveKokpit.setOnClickListener {
            if (!licenseManager.isAdmin(licenseManager.getLoggedInEmail())) return@setOnClickListener
            val url = editKokpitUrl.text.toString().trim()
            if (licenseManager.setKokpitUrl(url)) {
                showInRootDialog(
                    "Kokpit bağlantısı kaydedildi",
                    "Bu cihazda hemen kullanılır. Tüm kullanıcılara dağıtmak için güvenli yayın panelinde bağlantıyı yayınlayın.",
                    actions = listOf(
                        "Yayın panelini aç" to {
                        openWeb(
                            "https://oscar1907-fb.github.io/OscarMedya-Yayin/kokpit-admin.html?url=${Uri.encode(url)}",
                            showBar = true,
                            appKey = "",
                            appId = "kokpit",
                            supportsCredentials = false
                        )
                        },
                        "Kapat" to {}
                    )
                )
            } else {
                Toast.makeText(context, "Geçerli bir HTTP(S) Kokpit bağlantısı girin.", Toast.LENGTH_SHORT).show()
            }
        }
        btnResetDefaults.setOnClickListener {
            getProfilePrefs().edit().remove("hidden_shared_live_ids").apply()
            if (playlists.none { it.isDefault }) addDefaultPlaylists()
            applySharedMediaSources(sharedMediaSources.toList())
            savePlaylists(); renderSettingsPlaylists(); buildPlaylistChips()
            refreshSharedMediaCatalog(forceLists = true)
            if (!isIptvActiveMode) { allChannels.clear(); filteredChannels.clear() }
            Toast.makeText(
                context,
                "Varsayılan ve gizlenmiş ortak M3U listeleri geri yüklendi; kişisel M3U ve Xtream listeleriniz korundu.",
                Toast.LENGTH_SHORT
            ).show()
        }

        if (!isPhoneDevice) {
            val autoKbFields = listOf(
                editChannelSearch, editFilmSearch, editSeriesSearch, editRadioSearch, editFilmM3uUrl,
                editGallerySearch, editWebUrl, editM3uName, editM3uUrl,
                editXtreamName, editXtreamServer, editXtreamUser, editXtreamPass,
                editLicenseEmail, editLicenseKey, editAdminTargetEmail, editAdminNote, editAdminSearch,
                editGlobalAppName, editRemoteSyncUrl, editKokpitUrl, editGateEmail, editGatePassword
            )
            for (et in autoKbFields) {
                et.showSoftInputOnFocus = false
                et.setOnClickListener { carKeyboard.showForEditText(et) }
                et.onFocusChangeListener = View.OnFocusChangeListener { view, hasFocus ->
                    if (hasFocus) {
                        if (isFullscreen) hideFullscreenHud()
                        carKeyboard.showForEditText(view as EditText)
                    } else if (isFullscreen && carKeyboard.visibility != View.VISIBLE) {
                        showFullscreenHud()
                    }
                }
            }
        } else {
            editChannelSearch.onFocusChangeListener = View.OnFocusChangeListener { _, hasFocus ->
                if (isFullscreen) {
                    if (hasFocus) hideFullscreenHud() else showFullscreenHud()
                }
            }
        }
    }

    private fun setDefaultQuality(q: Int) {
        selectedMaxQuality = q
        getProfilePrefs().edit().putInt("tv_max_quality", selectedMaxQuality).apply()
        updateQualityLabel()
        refreshPlayerPrefsUi()
        exoPlayer?.let { ProStreamEngine.applyQuality(it, selectedMaxQuality, forceLowestForFastStart = false) }
        Toast.makeText(context, "Varsayılan Kalite: ${qualityLabelText()}", Toast.LENGTH_SHORT).show()
    }

    private fun refreshPlayerPrefsUi() {
        val pack = currentPack()
        if (!tvStartFullscreen) {
            btnTvStartPreview.background = ThemeEngine.accentButton3D(context, pack, 10f)
            btnTvStartPreview.setTextColor(0xFFFFFFFF.toInt())
            styleCardBtn(btnTvStartFull, pack)
        } else {
            styleCardBtn(btnTvStartPreview, pack)
            btnTvStartFull.background = ThemeEngine.accentButton3D(context, pack, 10f)
            btnTvStartFull.setTextColor(0xFFFFFFFF.toInt())
        }

        if (tvAutoResumeLast) {
            btnTvAutoResumeToggle.text = "✓ Son Kanalı Otomatik Aç"
            btnTvAutoResumeToggle.background = ThemeEngine.accentButton3D(context, pack, 10f)
            btnTvAutoResumeToggle.setTextColor(0xFFFFFFFF.toInt())
        } else {
            btnTvAutoResumeToggle.text = "✕ Son Kanalı Otomatik Açma"
            styleCardBtn(btnTvAutoResumeToggle, pack)
        }

        if (keepScreenOnPref) {
            btnKeepScreenOnToggle.text = "✓ Sürüşte Ekranı Uyanık Tut"
            btnKeepScreenOnToggle.background = ThemeEngine.accentButton3D(context, pack, 10f)
            btnKeepScreenOnToggle.setTextColor(0xFFFFFFFF.toInt())
        } else {
            btnKeepScreenOnToggle.text = "✕ Ekran Zaman Aşımı (Sistem)"
            styleCardBtn(btnKeepScreenOnToggle, pack)
        }

        val qBtns = listOf(
            btnDefQualAuto to 0,
            btnDefQual1080 to 1080,
            btnDefQual720 to 720,
            btnDefQual480 to 480
        )
        for ((b, q) in qBtns) {
            if (selectedMaxQuality == q) {
                b.background = ThemeEngine.accentButton3D(context, pack, 10f)
                b.setTextColor(0xFFFFFFFF.toInt())
            } else {
                styleCardBtn(b, pack)
            }
        }
    }

    private fun refreshSystemHealthUi() {
        val notifOk = BackgroundSyncWorker.canPostNotifications(context)
        txtHealthNotif.text = if (notifOk) "✅ Bildirim İzni: Açık (Duyurular etkin)" else "❌ Bildirim İzni: Kapalı (Bildirim gelmez)"
        txtHealthNotif.setTextColor(if (notifOk) 0xFF10B981.toInt() else 0xFFEF4444.toInt())

        val batteryFree = try {
            val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
            pm.isIgnoringBatteryOptimizations(context.packageName)
        } catch (_: Throwable) { false }
        txtHealthBattery.text = if (batteryFree) "✅ Pil Ayarı: Kısıtlama Yok (Arka plan serbest)" else "⚠ Pil Ayarı: Optimize Ediliyor (Kısıtsız önerilir)"
        txtHealthBattery.setTextColor(if (batteryFree) 0xFF10B981.toInt() else 0xFFF59E0B.toInt())

    }

    private fun openAppNotificationSettings() {
        try {
            val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (_: Throwable) {
            openAppDetailsSettings()
        }
    }

    private fun openAppDetailsSettings() {
        try {
            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (_: Throwable) {
            Toast.makeText(context, "Bu ayar telefonunuzdan açılabilir.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun clearSafeCaches() {
        try {
            webView.clearCache(true)
            Glide.get(context.applicationContext).clearMemory()
        } catch (_: Throwable) {}
        Thread {
            try {
                Glide.get(context.applicationContext).clearDiskCache()
            } catch (_: Throwable) {}
            try {
                val cacheFiles = context.cacheDir.listFiles() ?: emptyArray()
                for (f in cacheFiles) {
                    if (f.name.endsWith(".m3u") || f.name.endsWith(".cache") || f.name == "updates") {
                        f.deleteRecursively()
                    }
                }
            } catch (_: Throwable) {}
            mainHandler.post {
                Toast.makeText(context, "✅ Önbellek temizlendi (oturumlarınız ve listeleriniz korundu).", Toast.LENGTH_LONG).show()
            }
        }.start()
    }

    private fun navigateWebInput() {
        val q = editWebUrl.text.toString().trim()
        if (q.isNotEmpty()) {
            val target = if (q.contains(".") && !q.contains(" ")) {
                if (q.startsWith("http")) q else "https://$q"
            } else "https://www.google.com/search?q=${Uri.encode(q)}"
            webView.loadUrl(target)
        }
    }

    private fun handleGlobalBack() {
        if (activeInRootModal != null) {
            dismissInRootModal()
            return
        }
        carKeyboard.hide()
        if (fullscreenWebContainer.visibility == View.VISIBLE) { exitWebFullscreen(); return }
        if (isGalleryFullscreen) { setGalleryFullscreen(false); return }
        if (isWebImmersive) { toggleWebImmersive(false); return }
        if ((panelFilms.visibility == View.VISIBLE || panelSeries.visibility == View.VISIBLE) &&
            filmPlayerContainer.visibility == View.VISIBLE
        ) { closeFilmPlayer(); return }
        if (panelSeries.visibility == View.VISIBLE && seriesBrowseLevel != SeriesBrowseLevel.SHOWS) {
            navigateBackSeriesFolder()
            return
        }
        if (isFullscreen) { toggleTvFullscreen(false); return }
        if (panelWeb.visibility == View.VISIBLE && webView.canGoBack()) { webView.goBack(); return }
        if (navHistory.isNotEmpty()) {
            val previousApp = navHistory.removeAt(navHistory.lastIndex)
            if (previousApp == "home") showHomeGrid(preserveTvPlayback = true)
            else openAppById(previousApp, recordHistory = false)
            return
        }
        showHomeGrid(preserveTvPlayback = true)
    }

    private fun closeApplicationCleanly() {
        release()
        if (context is Activity) {
            context.finishAffinity()
        } else {
            try { context.javaClass.getMethod("finish").invoke(context) } catch (_: Exception) {}
        }
    }

    // =========================================================
    // EKRAN GEÇİŞLERİ
    // =========================================================
    private fun stopAllBackgroundMedia(clearTvPlayback: Boolean = false, nextWebUrl: String? = null) {
        exitWebFullscreen(); toggleTvFullscreen(false); toggleWebImmersive(false); carKeyboard.hide()
        if (isGalleryFullscreen) setGalleryFullscreen(false)
        workspaceTopBar.visibility = View.VISIBLE
        topBarDivider.visibility = View.VISIBLE
        hideWebControls()
        mainHandler.removeCallbacks(webRevealFallback)
        mainHandler.removeCallbacks(hideGalleryFullscreenControlsRunnable)
        if (filmPlayerContainer.visibility == View.VISIBLE) closeFilmPlayer()
        clearWebPageForTransition(nextWebUrl)
        mainHandler.removeCallbacks(restoreQualityRunnable)
        mainHandler.removeCallbacks(hideHudRunnable)
        if (clearTvPlayback) {
            exoPlayer?.stop()
            exoPlayer?.clearMediaItems()
            currentPlayingChannel = null
            currentChannelIndex = -1
            resumeTvAfterNavigation = false
            resumeTvAfterSurfaceLoss = false
            resumeFilmAfterSurfaceLoss = false
            resumeRadioAfterSurfaceLoss = false
            resumeGalleryAfterSurfaceLoss = false
        } else {
            resumeTvAfterNavigation = resumeTvAfterNavigation || exoPlayer?.playWhenReady == true
            exoPlayer?.pause()
        }
        resumeFilmAfterSurfaceLoss = false
        resumeRadioAfterSurfaceLoss = false
        resumeGalleryAfterSurfaceLoss = false
        filmPlayer?.stop(); filmPlayer?.clearMediaItems()
        radioPlayer?.stop(); radioPlayer?.clearMediaItems()
        radioWaveView.setPlaying(false)
        galleryPlayer?.stop(); galleryPlayer?.clearMediaItems()
        carMediaSession?.setInactive()
        activeWebAppKey = ""
        activeWebAppId = ""
        activeWebSupportsCredentials = false
        btnWebCredentials.visibility = View.GONE
        btnToggleWebVol.visibility = View.GONE
        btnToggleWebFull.visibility = View.GONE
        btnToggleSidebar.visibility = View.GONE
        webBottomMediaBar.visibility = View.GONE
        panelTv.visibility = View.GONE; panelFilms.visibility = View.GONE; panelSeries.visibility = View.GONE; panelRadio.visibility = View.GONE
        panelGallery.visibility = View.GONE; panelMirror.visibility = View.GONE
        panelWeb.visibility = View.GONE; panelSettings.visibility = View.GONE
    }

    private fun clearWebPageForTransition(nextUrl: String? = null) {
        mainHandler.removeCallbacks(webMediaPollRunnable)
        webView.stopLoading()
        webView.visibility = View.INVISIBLE
        lastWebMediaPlaying = null
        if (nextUrl != null) {
            webView.loadUrl(nextUrl)
        } else if (activeWebAppId.isNotEmpty()) {
            webView.evaluateJavascript(
                "(function(){document.querySelectorAll('video,audio').forEach(function(m){m.pause();m.muted=true;});})()"
            ) {
                if (!isReleased) {
                    webView.onPause()
                    flushCookiesAsync()
                }
            }
        } else {
            webView.onPause()
            flushCookiesAsync()
        }
    }

    fun pauseMediaForSurfaceLoss() {
        resumeTvAfterSurfaceLoss = resumeTvAfterSurfaceLoss || exoPlayer?.playWhenReady == true
        resumeFilmAfterSurfaceLoss = resumeFilmAfterSurfaceLoss || filmPlayer?.playWhenReady == true
        resumeRadioAfterSurfaceLoss = resumeRadioAfterSurfaceLoss || radioPlayer?.playWhenReady == true
        resumeGalleryAfterSurfaceLoss = resumeGalleryAfterSurfaceLoss || galleryPlayer?.playWhenReady == true
        if (panelWeb.visibility == View.VISIBLE) {
            flushCookiesAsync()
        }
        exoPlayer?.pause()
        filmPlayer?.pause()
        radioPlayer?.pause()
        galleryPlayer?.pause()
        radioWaveView.setPlaying(false)
        if (panelWeb.visibility != View.VISIBLE) carMediaSession?.setInactive()
    }

    fun resumeMediaAfterSurfaceRestored() {
        val access = licenseManager.checkAccess(licenseManager.getLoggedInEmail())
        if (!isAccessAllowedDuringRevalidation(access)) {
            showAuthGate()
            return
        }
        if (panelWeb.visibility == View.VISIBLE && activeWebAppId.isNotEmpty()) {
            webView.onResume()
            webView.resumeTimers()
            mainHandler.removeCallbacks(webMediaPollRunnable)
            mainHandler.post(webMediaPollRunnable)
        }
        if (panelTv.visibility == View.VISIBLE && resumeTvAfterSurfaceLoss) {
            exoPlayer?.play()
            currentPlayingChannel?.let {
                val prefix = if (isIptvActiveMode) "IPTV" else "Canlı TV"
                carMediaSession?.updatePlayback(true, it.name, "$prefix • ${it.group}")
            }
            resumeTvAfterSurfaceLoss = false
        }
        if ((panelFilms.visibility == View.VISIBLE || panelSeries.visibility == View.VISIBLE) &&
            filmPlayerContainer.visibility == View.VISIBLE && resumeFilmAfterSurfaceLoss
        ) {
            filmPlayer?.play()
            currentFilmItem?.let {
                carMediaSession?.updatePlayback(true, it.name, "${if (isSeriesPlayback) "Diziler" else "Sinema"} • ${it.group}")
            }
            resumeFilmAfterSurfaceLoss = false
        }
        if (panelRadio.visibility == View.VISIBLE && resumeRadioAfterSurfaceLoss) {
            radioPlayer?.play()
            radioWaveView.setPlaying(true)
            currentRadioItem?.let { carMediaSession?.updatePlayback(true, it.name, "Radyo • ${it.group}") }
            resumeRadioAfterSurfaceLoss = false
        }
        if (panelGallery.visibility == View.VISIBLE && resumeGalleryAfterSurfaceLoss) {
            galleryPlayer?.play()
            currentGalleryItem?.let { carMediaSession?.updatePlayback(true, it.title, "Galeri") }
            resumeGalleryAfterSurfaceLoss = false
        }
    }

    private fun animateSmoothEntry(target: View) {
        target.alpha = 0f; target.scaleX = 0.97f; target.scaleY = 0.97f
        target.visibility = View.VISIBLE
        target.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(200).start()
    }

    private fun showHomeGrid(preserveTvPlayback: Boolean = false) {
        stopAllBackgroundMedia(clearTvPlayback = !preserveTvPlayback)
        hideWebControls()
        currentAppId = "home"
        navHistory.clear()
        panelWorkspace.visibility = View.GONE
        renderHomeGrid()
        animateSmoothEntry(panelHomeGrid)
    }

    fun goHomeSafe() {
        if (!isReleased) showHomeGrid()
    }

    private fun openSettingsWithTab(tabIndex: Int) {
        if (currentAppId != "settings") {
            navHistory.add(currentAppId)
            if (navHistory.size > 15) navHistory.removeAt(0)
        }
        currentAppId = "settings"
        panelHomeGrid.visibility = View.GONE
        if (panelWorkspace.visibility != View.VISIBLE) animateSmoothEntry(panelWorkspace)
        syncVolumeUi()
        highlightSidebar("settings")
        setWorkspaceSidebarVisible(false)
        txtWorkspaceTitle.text = "Ayarlar"
        showSettingsPanel(tabIndex)
    }

    private fun openAppById(
        rawId: String,
        recordHistory: Boolean = true,
        targetUrl: String? = null
    ) {
        val id = if (rawId == "blutv") "hbomax" else rawId
        if (id == "exit") { closeApplicationCleanly(); return }
        if (recordHistory && currentAppId != id) {
            navHistory.add(currentAppId)
            if (navHistory.size > 15) navHistory.removeAt(0)
        }
        currentAppId = id
        panelHomeGrid.visibility = View.GONE
        if (panelWorkspace.visibility != View.VISIBLE) animateSmoothEntry(panelWorkspace)
        syncVolumeUi()
        highlightSidebar(id)

        val hideSidebarByDefault = id == "settings" || id == "tv" || id == "iptv" || id == "films" || id == "series" || id == "gallery" ||
            id == "mirror" ||
            id == "radio" || id == "kokpit" || (allAppDefinitions[id]?.url?.isNotEmpty() == true)
        setWorkspaceSidebarVisible(!hideSidebarByDefault)

        when (id) {
            "tv" -> { txtWorkspaceTitle.text = "Canlı TV"; showTvPanel(isIptvMode = false) }
            "iptv" -> { txtWorkspaceTitle.text = "IPTV Oynatıcı"; showTvPanel(isIptvMode = true) }
            "films" -> { txtWorkspaceTitle.text = "Sinema & Filmler"; showFilmsPanel() }
            "series" -> { txtWorkspaceTitle.text = "Diziler"; showSeriesPanel() }
            "radio" -> { txtWorkspaceTitle.text = "Canlı Radyo"; showRadioPanel() }
            "gallery" -> { txtWorkspaceTitle.text = "Galeri"; showGalleryPanel() }
            "mirror" -> { txtWorkspaceTitle.text = "Ekran Yansıtma"; showMirrorPanel() }
            "kokpit" -> {
                txtWorkspaceTitle.text = "Özel Kokpit"
                ensureLocationPermissionForKokpit()
                val url = licenseManager.getKokpitUrl()
                openWeb(url, showBar = false, appKey = "", appId = id, supportsCredentials = false)
                refreshRemoteConfig()
            }
            "settings" -> { txtWorkspaceTitle.text = "Ayarlar"; showSettingsPanel(0) }
            else -> {
                val app = allAppDefinitions[id] ?: return
                txtWorkspaceTitle.text = app.title
                val showAddr = (id == "chrome")
                val credKey = if (app.supportsCredentials) id else ""
                openWeb(
                    targetUrl ?: app.url,
                    showBar = showAddr,
                    appKey = credKey,
                    appId = id,
                    supportsCredentials = app.supportsCredentials
                )
            }
        }
    }

    // =========================================================
    // DİNAMİK SOL MENÜ, UYGULAMA GİZLE/GÖSTER & TEMA UYGULAMA
    // =========================================================
    private fun visibleTiles(): List<AppTile> =
        appTiles.filter { !hiddenAppIds.contains(it.id) || it.id == "settings" || it.id == "exit" }

    private fun loadHiddenApps() {
        hiddenAppIds.clear()
        val raw = getProfilePrefs().getString("hidden_app_ids_v1", "") ?: ""
        if (raw.isNotEmpty()) {
            for (part in raw.split(",")) {
                val clean = if (part.trim() == "blutv") "hbomax" else part.trim()
                if (clean.isNotEmpty() && clean != "settings" && clean != "exit") {
                    hiddenAppIds.add(clean)
                }
            }
        }
    }

    private fun saveHiddenApps() {
        getProfilePrefs().edit().putString("hidden_app_ids_v1", hiddenAppIds.joinToString(",")).apply()
        rebuildSidebarButtons()
        renderHomeGrid()
    }

    private fun renderAppVisibilityControls() {
        val pack = currentPack()
        val density = context.resources.displayMetrics.density
        appVisibilityContainer.removeAllViews()
        val manageable = allAppDefinitions.values.filter { it.id != "settings" && it.id != "exit" }
        val cols = 3
        val rows = (manageable.size + cols - 1) / cols
        for (r in 0 until rows) {
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, (38 * density).toInt()
                ).apply { bottomMargin = (6 * density).toInt() }
            }
            for (c in 0 until cols) {
                val idx = r * cols + c
                if (idx < manageable.size) {
                    val app = manageable[idx]
                    val isHidden = hiddenAppIds.contains(app.id)
                    val btn = Button(context).apply {
                        text = if (isHidden) "✕ ${app.title}" else "✓ ${app.title}"
                        textSize = 10f; isAllCaps = false; isSingleLine = true; setPadding(6, 0, 6, 0)
                        background = if (isHidden) ThemeEngine.roundedBox(context, pack.inputBg, pack.cardBorder, 8f)
                        else ThemeEngine.accentButton3D(context, pack, 8f)
                        setTextColor(if (isHidden) pack.textSecondary else 0xFFFFFFFF.toInt())
                        alpha = if (isHidden) 0.65f else 1f
                        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply {
                            if (c < cols - 1) rightMargin = (5 * density).toInt()
                        }
                        setOnClickListener {
                            if (hiddenAppIds.contains(app.id)) hiddenAppIds.remove(app.id)
                            else hiddenAppIds.add(app.id)
                            saveHiddenApps()
                            renderAppVisibilityControls()
                            renderHomeGrid()
                        }
                    }
                    row.addView(btn)
                } else {
                    row.addView(View(context).apply {
                        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
                    })
                }
            }
            appVisibilityContainer.addView(row)
        }
    }

    private fun rebuildSidebarButtons() {
        val density = context.resources.displayMetrics.density
        sidebarButtonsContainer.removeAllViews()
        sidebarButtonMap.clear()

        for (tile in visibleTiles()) {
            val btn = Button(context).apply {
                text = tile.title
                textSize = 9f; isAllCaps = false; setPadding(4, 2, 4, 2); maxLines = 2
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, (44 * density).toInt()
                ).apply { bottomMargin = (4 * density).toInt() }
                setOnClickListener { openAppById(tile.id) }
            }
            sidebarButtonMap[tile.id] = btn
            sidebarButtonsContainer.addView(btn)
        }
        highlightSidebar(currentAppId)
    }

    private fun highlightSidebar(activeId: String) {
        val pack = currentPack()
        for ((id, btn) in sidebarButtonMap) {
            if (id == activeId) {
                btn.background = ThemeEngine.accentButton3D(context, pack, 10f); btn.setTextColor(0xFFFFFFFF.toInt())
            } else if (id == "exit") {
                btn.background = ThemeEngine.roundedBox(context, 0xFF991B1B.toInt(), 0xFFEF4444.toInt(), 10f)
                btn.setTextColor(0xFFFFFFFF.toInt())
            } else {
                btn.background = ThemeEngine.card3D(context, pack, 10f); btn.setTextColor(pack.textPrimary)
            }
        }
    }

    private fun applyResizeModeUi() {
        when (resizeModeState) {
            0 -> {
                playerView.resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                btnResizeMode.text = "Görüntü: Sığdır"
            }
            1 -> {
                playerView.resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FILL
                btnResizeMode.text = "Görüntü: Doldur"
            }
            else -> {
                playerView.resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                btnResizeMode.text = "Görüntü: Yakın"
            }
        }
    }

    private fun applyTheme() {
        val pack = currentPack()
        applyThemeToViewTree(rootKokpitFrame, pack)
        styleWebControls()
        rootKokpitFrame.setBackgroundColor(pack.bgMain)

        homeTopBar.background = ThemeEngine.card3D(context, pack, 14f)
        txtHomeClock.setTextColor(pack.textPrimary)
        refreshAppNameUi()
        txtHomeTitle.setTextColor(pack.accent)
        txtHomeLicenseBadge.background = ThemeEngine.roundedBox(context, pack.inputBg, pack.accent, 8f)
        txtHomeLicenseBadge.setTextColor(pack.accent)

        updateNotificationButtonStyle()
        styleCardBtn(btnOrientHome, pack); styleCardBtn(btnThemeHome, pack)
        updateOrientButton(); updateEditModeUi()
        updateHomeGridSettingsUi()

        workspaceTopBar.setBackgroundColor(pack.topBarBg)
        topBarDivider.setBackgroundColor(pack.cardBorder)
        sidebarContainer.setBackgroundColor(pack.sidebarBg)
        sidebarDivider.setBackgroundColor(pack.cardBorder)
        txtClock.setTextColor(pack.textPrimary)
        txtWorkspaceTitle.setTextColor(pack.textPrimary)

        styleCardBtn(btnGlobalBack, pack)
        btnGlobalHome.background = ThemeEngine.accentButton3D(context, pack, 10f)
        btnGlobalHome.setTextColor(0xFFFFFFFF.toInt())
        for (homeButton in listOf(
            btnSettingsHome,
            btnMirrorHome,
            btnGalleryHome,
            btnGalleryHomeFullscreen,
            btnFilmHome,
            btnFilmPlayerHome,
            btnSeriesHome,
            btnTvHome,
            btnRadioHome
        )) {
            styleCardBtn(homeButton, pack)
        }
        btnTvHomeFullscreen.background = ThemeEngine.accentButton3D(context, pack, 10f)
        btnTvHomeFullscreen.setTextColor(0xFFFFFFFF.toInt())
        btnExitFullscreen.background = ThemeEngine.accentButton3D(context, pack, 10f)
        btnExitFullscreen.setTextColor(0xFFFFFFFF.toInt())
        styleCardBtn(btnToggleSidebar, pack)
        styleCardBtn(btnToggleWebVol, pack)
        styleCardBtn(btnToggleWebFull, pack)
        btnWebCredentials.background = ThemeEngine.accentButton3D(context, pack, 10f)
        styleCardBtn(btnGlobalKeyboard, pack)
        rebuildSidebarButtons()

        // Bölünmüş Canlı TV & IPTV Tema & Renk Şeritli Alt Bar
        channelListPanel.background = ThemeEngine.card3D(context, pack, 14f)
        txtNowPlaying.setTextColor(pack.textPrimary)
        txtTvBrandTitle.setTextColor(pack.textPrimary)
        txtTvClock.setTextColor(pack.textPrimary)
        styleCardBtn(btnFavCurrent, pack)
        styleCardBtn(btnToggleChannelList, pack)
        btnQuickAddIptv.background = ThemeEngine.accentButton3D(context, pack, 10f)
        playerBottomBar.background = ThemeEngine.card3D(context, pack, 10f)
        btnPlayPauseTv.background = ThemeEngine.accentButton3D(context, pack, 8f)
        styleCardBtn(btnTvMute, pack); styleCardBtn(btnTvVolDown, pack); styleCardBtn(btnTvVolUp, pack)
        txtTvVolPercent.setTextColor(pack.textPrimary)
        styleInput(editChannelSearch, pack); styleCardBtn(btnSearchKb, pack)
        styleCardBtn(btnCategoryFilter, pack)

        btnPrevChannel.background = makeManosControlDrawable(0xFFEF4444.toInt(), pack)
        btnPrevChannel.setTextColor(pack.textPrimary)
        btnNextChannel.background = makeManosControlDrawable(0xFF10B981.toInt(), pack)
        btnNextChannel.setTextColor(pack.textPrimary)
        btnTvQuickSearch.background = makeManosControlDrawable(0xFFF59E0B.toInt(), pack)
        btnTvQuickSearch.setTextColor(pack.textPrimary)
        btnFullscreen.background = makeManosControlDrawable(0xFF3B82F6.toInt(), pack)
        btnFullscreen.setTextColor(pack.textPrimary)
        btnResizeMode.background = makeManosControlDrawable(0xFFE2E8F0.toInt(), pack)
        btnResizeMode.setTextColor(pack.textPrimary)
        btnQualityMode.background = makeManosControlDrawable(0xFF14B8A6.toInt(), pack)
        btnQualityMode.setTextColor(pack.textPrimary)

        for (hb in listOf(btnHudPrev, btnHudBackCh, btnHudFav, btnHudNext, btnHudMute, btnHudVolDown, btnHudVolUp)) {
            hb.background = ThemeEngine.card3D(context, pack, 8f); hb.setTextColor(pack.textPrimary)
        }
        txtHudTitle.setTextColor(Color.WHITE)
        txtHudMeta.setTextColor(0xFFCBD5E1.toInt())
        txtZappingChannel.setTextColor(Color.WHITE)
        applyResizeModeUi(); updateQualityLabel(); updateCurrentFavButton()

        styleInput(editFilmSearch, pack); styleCardBtn(btnFilmSearchKb, pack)
        styleCardBtn(btnFilmCategory, pack)
        btnFilmRefresh.background = ThemeEngine.accentButton3D(context, pack, 10f)
        txtFilmStatus.setTextColor(pack.textSecondary)
        styleInput(editSeriesSearch, pack); styleCardBtn(btnSeriesSearchKb, pack)
        btnSeriesRefresh.background = ThemeEngine.accentButton3D(context, pack, 10f)
        styleCardBtn(btnSeriesBack, pack); styleCardBtn(btnSeriesCategory, pack)
        txtSeriesStatus.setTextColor(pack.textSecondary)
        txtSelectedSeriesTitle.setTextColor(pack.textPrimary)
        for (fb in listOf(btnFilmMute, btnFilmVolDown, btnFilmVolUp)) {
            fb.background = ThemeEngine.card3D(context, pack, 8f); fb.setTextColor(pack.textPrimary)
        }
        txtFilmPlayingTitle.setTextColor(Color.WHITE)
        txtFilmVolPercent.setTextColor(Color.WHITE)

        // Renkli & Hareketli Radyo Teması
        radioListPanel.background = ThemeEngine.card3D(context, pack, 14f)
        txtRadioTopName.setTextColor(pack.textPrimary)
        txtRadioBrandTitle.setTextColor(pack.textPrimary)
        txtRadioClock.setTextColor(pack.textPrimary)
        styleCardBtn(btnRadioFav, pack)
        styleInput(editRadioSearch, pack); styleCardBtn(btnRadioSearchKb, pack); styleCardBtn(btnRadioCategory, pack)
        radioNowCard.background = makeGradientRect(0xFF0F766E.toInt(), 0xFF0F172A.toInt(), 18f, 0x4434D399.toInt(), 1)
        radioEmblemBox.background = makeGradientRect(0xFF0284C7.toInt(), 0xFF1E3A8A.toInt(), 18f, 0x8838BDF8.toInt(), 2)
        txtRadioEmblem.setTextColor(Color.WHITE)
        txtRadioNowName.setTextColor(Color.WHITE)
        txtRadioNowGroup.setTextColor(0xFFCBD5E1.toInt())
        txtRadioStatus.background = ThemeEngine.roundedBox(context, 0xFF22C55E.toInt(), 0xFF4ADE80.toInt(), 16f)
        txtRadioStatus.setTextColor(0xFF052E16.toInt())
        btnRadioPrev.background = makeCircleDrawable(0x33FFFFFF, 0x66FFFFFF, 1)
        btnRadioNext.background = makeCircleDrawable(0x33FFFFFF, 0x66FFFFFF, 1)
        btnRadioPlayPause.background = makeCircleDrawable(0x44000000, 0xFFFFFFFF.toInt(), 2)
        btnRadioPrev.setTextColor(Color.WHITE)
        btnRadioNext.setTextColor(Color.WHITE)
        btnRadioPlayPause.setTextColor(Color.WHITE)
        btnRadioMute.background = makeCircleDrawable(0x33FFFFFF)
        btnRadioVolDown.background = makeCircleDrawable(0x33FFFFFF)
        btnRadioVolUp.background = makeCircleDrawable(0x33FFFFFF)
        btnRadioMute.setTextColor(0xFFFFFFFF.toInt())
        btnRadioVolDown.setTextColor(0xFFFFFFFF.toInt())
        btnRadioVolUp.setTextColor(0xFFFFFFFF.toInt())
        updateRadioFavButton()

        webBottomMediaBar.setBackgroundColor(pack.topBarBg)
        styleCardBtn(btnWebMute, pack); styleCardBtn(btnWebVolDown, pack); styleCardBtn(btnWebVolUp, pack)
        txtWebVolPercent.setTextColor(pack.textPrimary)

        btnGalRefresh.background = ThemeEngine.accentButton3D(context, pack, 10f)
        txtMirrorStatus.setTextColor(pack.textPrimary)
        btnStartMirror.background = ThemeEngine.accentButton3D(context, pack, 10f)
        styleCardBtn(btnStopMirror, pack)
        mirrorPhoneInfoCard.background = ThemeEngine.card3D(context, pack, 14f)
        txtMirrorPhoneMsg.setTextColor(pack.textSecondary)

        browserBar.setBackgroundColor(pack.topBarBg)
        styleCardBtn(btnWebBack, pack); styleCardBtn(btnWebReload, pack)
        styleInput(editWebUrl, pack); styleCardBtn(btnWebKb, pack)
        btnWebGo.background = ThemeEngine.accentButton3D(context, pack, 10f)

        // Sol Menülü Ayarlar & TV/Sistem Kartları
        settingsLeftMenu.setBackgroundColor(pack.sidebarBg)
        txtSettingsMenuHeader.setTextColor(pack.accent)
        settingsMenuDivider.setBackgroundColor(pack.cardBorder)
        txtXtreamListHeader.setTextColor(pack.accent)
        cardTvPrefs.background = ThemeEngine.card3D(context, pack, 14f)
        cardSystemHealth.background = ThemeEngine.card3D(context, pack, 14f)
        cardMaintenance.background = ThemeEngine.card3D(context, pack, 14f)
        secHomeScreenBox.background = ThemeEngine.card3D(context, pack, 14f)
        txtHomeGridTitle.setTextColor(pack.accent)
        txtHomeGridDescription.setTextColor(pack.textSecondary)
        txtHomeGridSizeLabel.setTextColor(pack.textPrimary)
        txtHomeGridTip.setTextColor(pack.textSecondary)
        txtTvPrefsTitle.setTextColor(pack.accent)
        txtTvStartModeLabel.setTextColor(pack.textSecondary)
        txtDefQualLabel.setTextColor(pack.textSecondary)
        txtHealthTitle.setTextColor(pack.accent)
        txtMaintenanceTitle.setTextColor(pack.accent)
        styleCardBtn(btnRefreshHealth, pack)
        styleCardBtn(btnFixHealthNotif, pack)
        styleCardBtn(btnFixHealthBattery, pack)
        styleCardBtn(btnClearCacheOnly, pack)
        refreshPlayerPrefsUi()
        refreshSystemHealthUi()

        val inputs = listOf(
            editM3uName, editM3uUrl, editXtreamName, editXtreamServer, editXtreamUser, editXtreamPass,
            editLicenseEmail,
            editLicenseKey, editAdminTargetEmail, editAdminNote, editAdminSearch,
            editFilmM3uUrl, editGlobalAppName, editRemoteSyncUrl, editKokpitUrl, editGateEmail, editGatePassword
        )
        for (inp in inputs) styleInput(inp, pack)

        btnAddM3u.background = ThemeEngine.accentButton3D(context, pack, 10f)
        btnAddXtream.background = ThemeEngine.accentButton3D(context, pack, 10f)
        styleCardBtn(btnLicKb, pack)
        btnActivateLicense.background = ThemeEngine.accentButton3D(context, pack, 10f)
        styleCardBtn(btnLogoutAccount, pack)
        btnAdminGenerateKey.background = ThemeEngine.accentButton3D(context, pack, 10f)
        styleCardBtn(btnAdminRefresh, pack); styleCardBtn(btnAdminSearchKb, pack)
        styleCardBtn(btnAdminPrevPage, pack); styleCardBtn(btnAdminNextPage, pack)

        updateCardBox.background = ThemeEngine.roundedBox(context, pack.inputBg, pack.accent, 12f)
        txtUpdateVersionInfo.setTextColor(pack.textPrimary)
        btnCheckUpdate.background = ThemeEngine.accentButton3D(context, pack, 10f)

        btnSaveFilmM3u.background = ThemeEngine.accentButton3D(context, pack, 10f)
        btnGoogleSignIn.background = ThemeEngine.accentButton3D(context, pack, 10f)
        styleCardBtn(btnOpenLicenseGate, pack)
        btnSaveGlobalAppName.background = ThemeEngine.accentButton3D(context, pack, 10f)
        styleCardBtn(btnSaveRemoteSyncUrl, pack)
        btnSaveKokpit.background = ThemeEngine.accentButton3D(context, pack, 10f)
        styleCardBtn(btnResetDefaults, pack)
        styleCardBtn(btnSetOrientAuto, pack); styleCardBtn(btnSetOrientLand, pack); styleCardBtn(btnSetOrientPort, pack)
        updateHomeGridSettingsUi()

        secXtreamBox.background = ThemeEngine.card3D(context, pack, 14f)
        licStatusCard.background = ThemeEngine.card3D(context, pack, 14f, true)
        accountCard.background = ThemeEngine.card3D(context, pack, 14f)
        adminPanelBox.background = ThemeEngine.card3D(context, pack, 14f)
        secGeneralBox.background = ThemeEngine.card3D(context, pack, 14f)

        for (sc in listOf(statCardTotal, statCardActive, statCardUnused, statCardExpired, statCardRevoked, statCardDeleted)) {
            sc.background = ThemeEngine.roundedBox(context, pack.inputBg, pack.cardBorder, 10f)
        }
        txtStatTotal.setTextColor(pack.textPrimary)
        txtAdminListTitle.setTextColor(pack.textPrimary)
        txtAdminRangeInfo.setTextColor(pack.textSecondary)
        txtAdminPageInfo.setTextColor(pack.textPrimary)

        txtLicStatusTitle.setTextColor(pack.textPrimary)
        txtLicDeviceId.setTextColor(pack.textSecondary)
        txtLicCountdown.setTextColor(pack.accent)
        txtAccountEmail.setTextColor(pack.textPrimary)
        txtAdminHeader.setTextColor(pack.accent)
        txtOrientLabel.setTextColor(pack.textPrimary)
        txtFilmM3uLabel.setTextColor(pack.textPrimary)
        txtAppVisibilityLabel.setTextColor(pack.textPrimary)
        txtAppNameLabel.setTextColor(pack.accent)
        txtKokpitLabel.setTextColor(pack.textPrimary)

        authCardBox.background = ThemeEngine.card3D(context, pack, 16f, true)
        txtGateTitle.setTextColor(pack.textPrimary)
        txtGateSubtitle.setTextColor(pack.textSecondary)
        btnGateActivate.background = ThemeEngine.accentButton3D(context, pack, 12f)
        styleCardBtn(btnGateSwitchEmail, pack)
        btnFilmPlayerHome.background = ThemeEngine.accentButton3D(context, pack, 8f)
        for (accentButton in listOf(
            btnGlobalHome, btnTvHomeFullscreen, btnExitFullscreen, btnQuickAddIptv,
            btnPlayPauseTv, btnFilmRefresh, btnSeriesRefresh, btnGalRefresh, btnStartMirror,
            btnWebGo, btnWebCredentials, btnAddM3u, btnAddXtream, btnActivateLicense, btnAdminGenerateKey,
            btnCheckUpdate, btnSaveFilmM3u, btnGoogleSignIn, btnSaveGlobalAppName,
            btnSaveKokpit, btnGateActivate, btnFilmPlayerHome
        )) {
            accentButton.setTextColor(Color.WHITE)
        }

        carKeyboard.applyTheme(pack)
        buildThemeButtons()
        renderAppVisibilityControls()
        showSettingsTab(currentSettingsTab)
        styleAdminPlanButtons()
        renderHomeGrid()
        buildPlaylistChips()
        filterChannels(editChannelSearch.text.toString(), preserveScroll = true)
        filmAdapter?.notifyDataSetChanged()
        radioAdapter?.notifyDataSetChanged()
        seriesAdapter?.notifyDataSetChanged()
        renderSettingsPlaylists()
        renderXtreamAccounts()
        if (licenseManager.isAdmin(licenseManager.getLoggedInEmail())) renderAdminKeys()
    }

    private fun styleCardBtn(btn: Button, pack: ThemeEngine.ThemePack) {
        btn.background = ThemeEngine.card3D(context, pack, 10f)
        btn.setTextColor(pack.textPrimary)
    }

    private fun applyThemeToViewTree(view: View, pack: ThemeEngine.ThemePack) {
        when (view) {
            is EditText -> styleInput(view, pack)
            is CompoundButton -> {
                view.setTextColor(pack.textPrimary)
                view.buttonTintList = ColorStateList.valueOf(pack.accent)
            }
            is TextView -> view.setTextColor(
                when (view.id) {
                    R.id.txtStatActive -> 0xFF16A34A.toInt()
                    R.id.txtStatUnused -> 0xFF0284C7.toInt()
                    R.id.txtStatExpired -> 0xFFD97706.toInt()
                    R.id.txtStatRevoked -> 0xFFDC2626.toInt()
                    R.id.txtStatDeleted -> 0xFF64748B.toInt()
                    else -> pack.textPrimary
                }
            )
        }
        if (view is ViewGroup) {
            for (index in 0 until view.childCount) {
                applyThemeToViewTree(view.getChildAt(index), pack)
            }
        }
    }

    private fun styleInput(et: EditText, pack: ThemeEngine.ThemePack) {
        et.background = ThemeEngine.roundedBox(context, pack.inputBg, pack.cardBorder, 10f)
        et.setTextColor(pack.textPrimary)
        et.setHintTextColor(pack.textSecondary)
    }

    private fun buildThemeButtons() {
        val pack = currentPack()
        themeButtonsContainer.removeAllViews()
        for (t in ThemeEngine.themes) {
            val active = t.id == currentThemeId
            val btn = Button(context).apply {
                text = if (active) "✓ ${t.name} (Aktif)" else t.name
                isAllCaps = false; textSize = 13f
                background = if (active) ThemeEngine.accentButton3D(context, pack, 12f) else ThemeEngine.card3D(context, pack, 12f)
                setTextColor(if (active) 0xFFFFFFFF.toInt() else pack.textPrimary)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, (46 * context.resources.displayMetrics.density).toInt()
                ).apply { bottomMargin = (8 * context.resources.displayMetrics.density).toInt() }
                setOnClickListener {
                    currentThemeId = t.id; getProfilePrefs().edit().putString("theme_id", t.id).apply(); applyTheme()
                }
            }
            themeButtonsContainer.addView(btn)
        }
    }// =========================================================
    // ANA IZGARA: SÜRÜKLE-BIRAK SIRALAMA & PROFİL YÜKLEME
    // =========================================================
    private fun loadProfileState() {
        val p = getProfilePrefs()
        currentThemeId = p.getString("theme_id", "tvbox_dark") ?: "tvbox_dark"
        currentOrientMode = p.getString("orient_mode", "auto") ?: "auto"
        selectedMaxQuality = p.getInt("tv_max_quality", 0)
        tvStartFullscreen = p.getBoolean("tv_start_fullscreen", false)
        tvAutoResumeLast = p.getBoolean("tv_auto_resume_last", true)
        keepScreenOnPref = p.getBoolean("keep_screen_on", true)
        homeGridSizeMode = p.getString("home_grid_size_mode", "auto") ?: "auto"
        rootKokpitFrame.keepScreenOn = keepScreenOnPref
        (context as? PhoneMainActivity)?.applyOrientationMode(currentOrientMode)
        loadPlaylists(); loadXtreamPlaylists(); loadFavorites(); loadRadioFavorites(); loadHiddenApps(); loadAppTilesOrder()
    }

    private fun saveAndApplyOrientation(mode: String) {
        currentOrientMode = mode
        getProfilePrefs().edit().putString("orient_mode", mode).apply()
        updateOrientButton()
        (context as? PhoneMainActivity)?.applyOrientationMode(mode)
    }

    private fun updateOrientButton() {
        btnOrientHome.text = when (currentOrientMode) {
            "landscape" -> "📱 Yatay"; "portrait" -> "📱 Dikey"; else -> "🔄 Oto"
        }
        applyHomeHeaderLayout()
    }

    fun onOrientationChanged() {
        applyHomeHeaderLayout()
        if (panelHomeGrid.visibility == View.VISIBLE) renderHomeGrid()
        if (panelGallery.visibility == View.VISIBLE) {
            if (isGalleryFullscreen) currentGalleryItem?.let(::applyGalleryResizeMode)
            else applyGalleryResponsiveLayout()
        }
    }

    private fun loadAppTilesOrder() {
        val defaultOrder = allAppDefinitions.keys.joinToString(",")
        val savedOrder = getProfilePrefs().getString("home_grid_order_v3", defaultOrder) ?: defaultOrder
        val ids = savedOrder.split(",")
            .map { if (it.trim() == "blutv") "hbomax" else it.trim() }
            .filter { allAppDefinitions.containsKey(it) }
            .distinct()
            .toMutableList()

        if (!ids.contains("ytmusic")) {
            val ytIdx = ids.indexOf("youtube")
            if (ytIdx >= 0) ids.add(ytIdx + 1, "ytmusic") else ids.add(0, "ytmusic")
        }
        if (!ids.contains("iptv")) {
            val tvIdx = ids.indexOf("tv")
            if (tvIdx >= 0) ids.add(tvIdx + 1, "iptv") else ids.add("iptv")
        }
        for (k in allAppDefinitions.keys) {
            if (!ids.contains(k)) {
                val settingsIdx = ids.indexOf("settings")
                if (settingsIdx >= 0 && k != "settings" && k != "exit") ids.add(settingsIdx, k)
                else ids.add(k)
            }
        }
        appTiles.clear()
        for (id in ids) appTiles.add(allAppDefinitions[id]!!)
    }

    private fun saveAppTilesOrder() {
        getProfilePrefs().edit().putString("home_grid_order_v3", appTiles.joinToString(",") { it.id }).apply()
        rebuildSidebarButtons()
    }

    private fun updateEditModeUi() {
        val pack = currentPack()
        if (isEditOrderMode) {
            btnToggleEditOrder.text = "✓ Bitti"
            btnToggleEditOrder.background = ThemeEngine.accentButton3D(context, pack, 10f)
            btnToggleEditOrder.setTextColor(0xFFFFFFFF.toInt())
            txtEditHint.visibility = View.VISIBLE
        } else {
            btnToggleEditOrder.text = "⇄ Sırala"
            styleCardBtn(btnToggleEditOrder, pack)
            txtEditHint.visibility = View.GONE
        }
        applyHomeHeaderLayout()
    }

    private fun applyHomeHeaderLayout() {
        val density = context.resources.displayMetrics.density
        val widthDp = if (homeTopBar.width > 0) {
            (homeTopBar.width / density).toInt()
        } else {
            context.resources.configuration.screenWidthDp
        }
        val compact = widthDp in 1..519
        fun setCompactButton(button: Button, compactText: String, fullText: String) {
            button.text = if (compact) compactText else fullText
            button.textSize = if (compact) 14f else 11f
            button.setPadding(if (compact) 0 else dp(8), 0, if (compact) 0 else dp(8), 0)
            button.layoutParams = button.layoutParams.apply {
                width = if (compact) dp(36) else LinearLayout.LayoutParams.WRAP_CONTENT
            }
        }
        setCompactButton(
            btnOrientHome,
            "↻",
            when (currentOrientMode) {
                "landscape" -> "📱 Yatay"
                "portrait" -> "📱 Dikey"
                else -> "🔄 Oto"
            }
        )
        setCompactButton(btnThemeHome, "🎨", "🎨 Tema")
        setCompactButton(btnToggleEditOrder, if (isEditOrderMode) "✓" else "⇄", if (isEditOrderMode) "✓ Bitti" else "⇄ Sırala")
        txtHomeLicenseBadge.visibility = if (widthDp in 1..399) View.GONE else View.VISIBLE
    }

    private fun setHomeGridSizeMode(mode: String) {
        if (mode !in setOf("auto", "compact", "comfortable")) return
        homeGridSizeMode = mode
        getProfilePrefs().edit().putString("home_grid_size_mode", mode).apply()
        updateHomeGridSettingsUi()
        renderHomeGrid()
    }

    private fun updateHomeGridSettingsUi(columns: Int = 0, rows: Int = 0, appCount: Int = 0) {
        val pack = currentPack()
        val compactLabels = context.resources.configuration.screenWidthDp < 420
        val options = listOf(
            btnGridAuto to ("auto" to if (compactLabels) "Oto" else "Otomatik sığdır"),
            btnGridCompact to ("compact" to "Kompakt"),
            btnGridComfortable to ("comfortable" to "Rahat")
        )
        for ((button, option) in options) {
            val selected = homeGridSizeMode == option.first
            button.text = if (selected) "✓ ${option.second}" else option.second
            button.contentDescription = when (option.first) {
                "auto" -> "Otomatik sığdır"
                "compact" -> "Kompakt kart boyutu"
                else -> "Rahat kart boyutu"
            }
            button.background = if (selected) ThemeEngine.accentButton3D(context, pack, 10f)
            else ThemeEngine.card3D(context, pack, 10f)
            button.setTextColor(if (selected) 0xFFFFFFFF.toInt() else pack.textPrimary)
        }
        txtHomeGridInfo.background = ThemeEngine.roundedBox(context, pack.inputBg, pack.cardBorder, 10f)
        txtHomeGridInfo.setTextColor(pack.textSecondary)
        txtHomeGridInfo.text = if (columns > 0 && rows > 0) {
            "$appCount uygulama · $columns sütun × $rows satır · ${when (homeGridSizeMode) {
                "compact" -> "Kompakt"
                "comfortable" -> "Rahat"
                else -> "Otomatik sığdır"
            }}"
        } else {
            "Kartlar kullanılabilir ekran alanına göre boyutlanır; gerektiğinde ızgara kaydırılabilir."
        }
    }

    private fun applyResponsiveSettingsLayout() {
        val density = context.resources.displayMetrics.density
        val widthDp = if (panelSettings.width > 0) {
            (panelSettings.width / density).toInt()
        } else {
            context.resources.configuration.screenWidthDp
        }
        val compact = widthDp < 600
        settingsLeftMenu.layoutParams = settingsLeftMenu.layoutParams.apply {
            width = dp(if (compact) 58 else 176)
        }
        settingsLeftMenu.setPadding(dp(if (compact) 3 else 10), dp(10), dp(if (compact) 3 else 10), dp(10))
        txtSettingsMenuHeader.text = if (compact) "⚙" else "⚙ AYARLAR MENÜSÜ"
        txtSettingsMenuHeader.gravity = if (compact) Gravity.CENTER else Gravity.CENTER_VERTICAL

        val tabs = listOf(
            tabM3u to ("📡 M3U Listeleri" to "📡"),
            tabXtream to ("🔑 Xtream IPTV" to "🔑"),
            tabPlayer to ("📺 TV & Sistem" to "📺"),
            tabThemes to ("🎨 Temalar" to "🎨"),
            tabLicense to ("🛡 Lisans & Hesap" to "🛡"),
            tabGeneral to ("⚙ Genel & Menü" to "⚙"),
            tabHomeScreen to ("▦ Ana Ekran" to "▦")
        )
        for ((button, labels) in tabs) {
            button.text = if (compact) labels.second else labels.first
            button.gravity = if (compact) Gravity.CENTER else Gravity.CENTER_VERTICAL or Gravity.START
            button.setPadding(if (compact) 0 else dp(12), 0, if (compact) 0 else dp(8), 0)
            button.minWidth = if (compact) 0 else dp(64)
            button.contentDescription = labels.first
        }

        val m3uRow = editM3uName.parent as? LinearLayout ?: return
        m3uRow.orientation = if (compact) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
        editM3uName.layoutParams = (editM3uName.layoutParams as LinearLayout.LayoutParams).apply {
            width = if (compact) LinearLayout.LayoutParams.MATCH_PARENT else dp(140)
            weight = 0f
            bottomMargin = if (compact) dp(6) else 0
        }
        editM3uUrl.layoutParams = (editM3uUrl.layoutParams as LinearLayout.LayoutParams).apply {
            width = if (compact) LinearLayout.LayoutParams.MATCH_PARENT else 0
            weight = if (compact) 0f else 1f
            bottomMargin = if (compact) dp(6) else 0
        }
        btnAddM3u.layoutParams = (btnAddM3u.layoutParams as LinearLayout.LayoutParams).apply {
            width = if (compact) LinearLayout.LayoutParams.MATCH_PARENT else LinearLayout.LayoutParams.WRAP_CONTENT
        }
        val settingsContent = panelSettings.getChildAt(2) as? FrameLayout
        settingsContent?.setPadding(dp(if (compact) 7 else 12), dp(if (compact) 8 else 12), dp(if (compact) 7 else 12), dp(if (compact) 8 else 12))
        updateHomeGridSettingsUi()
    }

    private fun renderHomeGrid() {
        val pack = currentPack()
        homeGridContainer.removeAllViews()
        val visList = visibleTiles()
        if (visList.isEmpty()) {
            txtHomeGridInfo.text = "Ana ekranda gösterilecek uygulama yok."
            return
        }
        val isPortrait = context.resources.configuration.orientation == Configuration.ORIENTATION_PORTRAIT
        val density = context.resources.displayMetrics.density
        val widthPx = homeGridScroll.width.takeIf { it > 0 }
            ?: context.resources.displayMetrics.widthPixels
        val availableHeightPx = homeGridScroll.height.takeIf { it > 0 }
            ?: (context.resources.displayMetrics.heightPixels - homeTopBar.height - dp(36))
        val widthDp = (widthPx / density).toInt().coerceAtLeast(1)
        val heightDp = (availableHeightPx / density).toInt().coerceAtLeast(1)
        val (minimumTileWidth, minimumTileHeight, maximumTileHeight) = when (homeGridSizeMode) {
            "compact" -> Triple(58, 44, 82)
            "comfortable" -> Triple(112, 84, 156)
            else -> Triple(64, 50, 112)
        }
        val maxColumns = (widthDp / minimumTileWidth).coerceIn(1, if (isPortrait) 6 else 9)
        val rowGapDp = 5
        var columns = 1
        var cardHeightDp = 1
        var bestHeight = -1
        var bestMeetsMinimum = false
        for (candidateColumns in 1..maxColumns) {
            val tileWidth = widthDp / candidateColumns - 12
            if (tileWidth < minimumTileWidth) continue
            val candidateRows = (visList.size + candidateColumns - 1) / candidateColumns
            val candidateHeight = (heightDp - rowGapDp * (candidateRows - 1)) / candidateRows
            val meetsMinimum = candidateHeight >= minimumTileHeight
            val scoreHeight = candidateHeight.coerceAtMost(maximumTileHeight)
            if ((meetsMinimum && !bestMeetsMinimum) ||
                (meetsMinimum == bestMeetsMinimum && scoreHeight > bestHeight)
            ) {
                columns = candidateColumns
                cardHeightDp = candidateHeight.coerceAtLeast(1)
                bestHeight = scoreHeight
                bestMeetsMinimum = meetsMinimum
            }
        }
        if (bestHeight < 0) {
            columns = 1
            cardHeightDp = ((heightDp - rowGapDp * (visList.size - 1)) / visList.size)
                .coerceAtLeast(minimumTileHeight)
        } else if (!bestMeetsMinimum) {
            cardHeightDp = minimumTileHeight
        }
        val rows = (visList.size + columns - 1) / columns
        cardHeightDp = cardHeightDp.coerceAtMost(maximumTileHeight)
        val cardHeight = (cardHeightDp * density).toInt().coerceAtLeast(dp(1))
        val marginPx = dp(5)
        applyHomeHeaderLayout()
        updateHomeGridSettingsUi(columns, rows, visList.size)

        for (r in 0 until rows) {
            val rowLayout = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, cardHeight).apply {
                    bottomMargin = dp(rowGapDp)
                }
            }
            for (c in 0 until columns) {
                val index = r * columns + c
                if (index < visList.size) {
                    val tile = visList[index]
                    val realIdx = appTiles.indexOfFirst { it.id == tile.id }
                    val cardView = LayoutInflater.from(context).inflate(R.layout.item_home_tile, rowLayout, false)
                    val tileRoot = cardView.findViewById(R.id.tileRoot) as LinearLayout
                    val tileIconImg = cardView.findViewById(R.id.tileIconImg) as ImageView
                    val tileTitle = cardView.findViewById(R.id.tileTitle) as TextView

                    tileIconImg.setImageDrawable(AppIcons.createIcon(context, tile.id))
                    val maxIconSize = if (homeGridSizeMode == "comfortable") 68 else 54
                    val iconSize = dp((cardHeightDp * 0.42f).toInt().coerceIn(20, maxIconSize))
                    tileIconImg.layoutParams = tileIconImg.layoutParams.apply {
                        width = iconSize
                        height = iconSize
                        if (this is LinearLayout.LayoutParams) {
                            bottomMargin = if (cardHeightDp < 60) 0 else dp(4)
                        }
                    }
                    tileTitle.text = tile.title

                    val selected = isEditOrderMode && realIdx == selectedSwapIndex
                    tileRoot.background = ThemeEngine.card3D(context, pack, 16f, selected)
                    tileTitle.setTextColor(if (selected) pack.accent else pack.textPrimary)
                    tileTitle.textSize = when {
                        homeGridSizeMode == "comfortable" && cardHeightDp >= 120 -> 14f
                        cardHeightDp < 54 -> 9f
                        cardHeightDp < 70 -> 10f
                        cardHeightDp < 88 -> 11f
                        else -> 13f
                    }
                    val verticalPadding = if (cardHeightDp < 60) 1 else 3
                    tileRoot.setPadding(dp(4), dp(verticalPadding), dp(4), dp(verticalPadding))

                    cardView.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply {
                        setMargins(marginPx, 0, marginPx, 0)
                    }

                    cardView.setOnClickListener {
                        if (isEditOrderMode && realIdx >= 0) {
                            if (selectedSwapIndex == -1) { selectedSwapIndex = realIdx; renderHomeGrid() }
                            else if (selectedSwapIndex == realIdx) { selectedSwapIndex = -1; renderHomeGrid() }
                            else {
                                Collections.swap(appTiles, selectedSwapIndex, realIdx)
                                saveAppTilesOrder(); selectedSwapIndex = -1; renderHomeGrid()
                            }
                        } else openAppById(tile.id)
                    }

                    cardView.setOnLongClickListener { v ->
                        val clip = ClipData("tile_idx", arrayOf(ClipDescription.MIMETYPE_TEXT_PLAIN), ClipData.Item(realIdx.toString()))
                        val shadow = View.DragShadowBuilder(v)
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                            v.startDragAndDrop(clip, shadow, realIdx, 0)
                        } else {
                            @Suppress("DEPRECATION")
                            v.startDrag(clip, shadow, realIdx, 0)
                        }
                        true
                    }

                    cardView.setOnDragListener { _, event ->
                        when (event.action) {
                            DragEvent.ACTION_DRAG_ENTERED -> { tileRoot.background = ThemeEngine.card3D(context, pack, 16f, true); true }
                            DragEvent.ACTION_DRAG_EXITED, DragEvent.ACTION_DRAG_ENDED -> { tileRoot.background = ThemeEngine.card3D(context, pack, 16f, false); true }
                            DragEvent.ACTION_DROP -> {
                                val fromIdx = event.localState as? Int ?: return@setOnDragListener false
                                if (fromIdx in appTiles.indices && realIdx in appTiles.indices && fromIdx != realIdx) {
                                    val moved = appTiles.removeAt(fromIdx)
                                    appTiles.add(realIdx, moved)
                                    saveAppTilesOrder(); renderHomeGrid()
                                }
                                true
                            }
                            else -> true
                        }
                    }

                    rowLayout.addView(cardView)
                } else {
                    val spacer = View(context)
                    spacer.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
                    rowLayout.addView(spacer)
                }
            }
            homeGridContainer.addView(rowLayout)
        }
    }

    // =========================================================
    // AFİŞLİ SİNEMA / FİLMLER MODÜLÜ (OTOMATİK SÖNEN ÜST BAR)
    // =========================================================
    private fun showFilmsPanel() {
        stopAllBackgroundMedia()
        setWorkspaceSidebarVisible(false)
        btnToggleSidebar.visibility = View.VISIBLE
        moveFilmPlayerTo(panelFilms)
        filmPlayerContainer.visibility = View.GONE
        filmBrowserLayout.visibility = View.VISIBLE
        editFilmSearch.clearFocus()
        carKeyboard.hide()
        animateSmoothEntry(panelFilms)
        if (allFilms.isEmpty()) fetchFilmsCatalog(forceRefresh = false)
        else filterFilms(editFilmSearch.text.toString())
    }

    fun getFilmScrollAnchor(): PointF? {
        val activeGrid = when {
            panelFilms.visibility == View.VISIBLE &&
                filmBrowserLayout.visibility == View.VISIBLE &&
                filmPlayerContainer.visibility != View.VISIBLE -> gridFilms
            panelSeries.visibility == View.VISIBLE &&
                seriesBrowserLayout.visibility == View.VISIBLE &&
                filmPlayerContainer.visibility != View.VISIBLE -> gridSeries
            else -> return null
        }
        if (!activeGrid.isShown || activeGrid.width <= 0 || activeGrid.height <= 0) return null
        val rootLocation = IntArray(2)
        val gridLocation = IntArray(2)
        rootView.getLocationInWindow(rootLocation)
        activeGrid.getLocationInWindow(gridLocation)
        return PointF(
            gridLocation[0] - rootLocation[0] + activeGrid.width / 2f,
            gridLocation[1] - rootLocation[1] + activeGrid.height / 2f
        )
    }

    fun flingFilmGrid(velocityX: Float, velocityY: Float) {
        if (getFilmScrollAnchor() == null || kotlin.math.abs(velocityY) <= kotlin.math.abs(velocityX)) return
        val activeGrid = if (panelSeries.visibility == View.VISIBLE) gridSeries else gridFilms
        activeGrid.fling(velocityY.toInt())
    }

    private fun showSeriesPanel() {
        stopAllBackgroundMedia()
        setWorkspaceSidebarVisible(false)
        btnToggleSidebar.visibility = View.VISIBLE
        seriesBrowseLevel = SeriesBrowseLevel.SHOWS
        selectedSeriesShow = null
        selectedSeriesSeason = null
        btnSeriesCategory.text = if (selectedSeriesCategory == "ALL") "Tüm Türler ▾" else "${selectedSeriesCategory.take(32)} ▾"
        moveFilmPlayerTo(panelFilms)
        filmPlayerContainer.visibility = View.GONE
        seriesBrowserLayout.visibility = View.VISIBLE
        animateSmoothEntry(panelSeries)
        renderSeriesGrid(editSeriesSearch.text.toString())
        if (allSeriesShows.isEmpty()) fetchSeriesCatalog(forceRefresh = false)
    }

    private fun loadCachedSharedMediaCatalog() {
        try {
            applySharedMediaSources(SharedMediaCatalog.readCached(context))
        } catch (error: Exception) {
            sharedCatalogLoadError = error.message ?: "Önbellekteki ortak kaynak kataloğu okunamadı."
        }
    }

    private fun refreshSharedMediaCatalog(forceLists: Boolean = false) {
        Thread {
            try {
                val sources = SharedMediaCatalog.fetchAndCache(context)
                mainHandler.post {
                    sharedCatalogLoadError = null
                    applySharedMediaSources(sources)
                    refreshVisibleSharedLists(forceLists)
                }
            } catch (error: Exception) {
                mainHandler.post {
                    sharedCatalogLoadError = error.message ?: "Ortak kaynak kataloğu indirilemedi."
                    if (sharedMediaSources.isEmpty()) {
                        txtSeriesStatus.text = "⚠ Ortak kaynak listesi yüklenemedi. İnternet bağlantısını kontrol edin."
                        txtSeriesStatus.visibility = View.VISIBLE
                    }
                    refreshVisibleSharedLists(forceLists)
                }
            }
        }.start()
    }

    private fun applySharedMediaSources(sources: List<SharedMediaSource>) {
        val selectedPlaylistUrl = playlists.getOrNull(currentPlaylistIndex)?.url
        sharedMediaSources.clear()
        sharedMediaSources.addAll(sources)

        playlists.removeAll { it.isShared }
        val hiddenIds = getProfilePrefs().getStringSet("hidden_shared_live_ids", mutableSetOf()).orEmpty()
        playlists.addAll(
            sources.filter { it.type == "live" }
                .filterNot { it.id in hiddenIds }
                .map { PlaylistItem(it.name, it.url, isShared = true, sharedId = it.id) }
        )
        if (currentPlaylistIndex >= 0) {
            val restoredIndex = playlists.indexOfFirst { it.url == selectedPlaylistUrl }
            currentPlaylistIndex = if (restoredIndex >= 0) restoredIndex else if (playlists.isEmpty()) -1 else 0
        }
        buildPlaylistChips()
        renderSettingsPlaylists()
    }

    private fun refreshVisibleSharedLists(forceRefresh: Boolean) {
        if (panelFilms.visibility == View.VISIBLE) fetchFilmsCatalog(forceRefresh)
        if (panelSeries.visibility == View.VISIBLE) fetchSeriesCatalog(forceRefresh)
        if (panelRadio.visibility == View.VISIBLE) {
            fetchSharedRadios(forceRefresh)
        }
    }

    private fun loadM3uSourceItems(name: String, url: String, forceRefresh: Boolean): List<ProStreamEngine.StreamItem> {
        val cacheFile = ProStreamEngine.cacheFile(context, url)
        val cachedText = ProStreamEngine.readCache(cacheFile)
        val cachedItems = cachedText?.let { ProStreamEngine.parseM3u(it, name) }.orEmpty()
        if (!forceRefresh && cachedItems.isNotEmpty()) return cachedItems

        return try {
            val freshText = ProStreamEngine.downloadText(url)
            val freshItems = ProStreamEngine.parseM3u(freshText, name)
            if (freshItems.isNotEmpty()) {
                ProStreamEngine.writeCache(cacheFile, freshText)
                freshItems
            } else {
                cachedItems
            }
        } catch (error: Exception) {
            if (cachedItems.isNotEmpty()) cachedItems
            else throw IllegalStateException("$name kaynağı indirilemedi.", error)
        }
    }

    private fun fetchSharedRadios(forceRefresh: Boolean) {
        val sources = sharedMediaSources.filter { it.type == "radio" }
        if (sources.isEmpty()) return
        Thread {
            val loaded = mutableListOf<ProStreamEngine.StreamItem>()
            val failures = mutableListOf<String>()
            for (source in sources) {
                try {
                    loaded.addAll(loadM3uSourceItems(source.name, source.url, forceRefresh))
                } catch (error: Exception) {
                    failures.add(error.message ?: source.name)
                }
            }
            mainHandler.post {
                allRadios.clear()
                allRadios.addAll(RadioCatalog.defaultStations())
                allRadios.addAll(loaded)
                if (panelRadio.visibility == View.VISIBLE) filterRadios(editRadioSearch.text.toString())
                if (failures.isNotEmpty() && panelRadio.visibility == View.VISIBLE) {
                    txtRadioStatus.text = "⚠ Bazı ortak radyo listeleri yüklenemedi."
                }
            }
        }.start()
    }

    private fun fetchFilmsCatalog(forceRefresh: Boolean) {
        val url = getProfilePrefs().getString("film_m3u_url", RadioCatalog.DEFAULT_FILM_M3U_URL)
            ?.ifBlank { RadioCatalog.DEFAULT_FILM_M3U_URL } ?: RadioCatalog.DEFAULT_FILM_M3U_URL
        val sources = (listOf(SharedMediaSource("personal-films", "Sinema", "film", url)) +
            sharedMediaSources.filter { it.type == "film" })
            .distinctBy { it.url }
        txtFilmStatus.visibility = View.VISIBLE
        txtFilmStatus.text = "⏳ Sinema arşivi yükleniyor..."

        Thread {
            val loaded = mutableListOf<ProStreamEngine.StreamItem>()
            val failures = mutableListOf<String>()
            for (source in sources) {
                try {
                    loaded.addAll(loadM3uSourceItems(source.name, source.url, forceRefresh))
                } catch (error: Exception) {
                    failures.add(error.message ?: source.name)
                }
            }
            mainHandler.post {
                allFilms.clear()
                allFilms.addAll(loaded.distinctBy { it.url })
                filterFilms(editFilmSearch.text.toString())
                if (allFilms.isEmpty()) {
                    txtFilmStatus.text = if (failures.isNotEmpty()) {
                        "⚠ Film kaynakları yüklenemedi. İnterneti veya Ayarlar > Sinema linkini kontrol edin."
                    } else {
                        "⚠ Film listesi boş."
                    }
                    txtFilmStatus.visibility = View.VISIBLE
                } else if (failures.isNotEmpty()) {
                    txtFilmStatus.text = "⚠ Bazı film listeleri yüklenemedi; erişilebilen kaynaklar gösteriliyor."
                    txtFilmStatus.visibility = View.VISIBLE
                } else {
                    txtFilmStatus.visibility = View.GONE
                }
            }
        }.start()
    }

    private fun fetchSeriesCatalog(forceRefresh: Boolean) {
        val sources = sharedMediaSources.filter { it.type == "series" }
        if (sources.isEmpty()) {
            allSeriesShows.clear()
            seriesBrowseLevel = SeriesBrowseLevel.SHOWS
            selectedSeriesShow = null
            selectedSeriesSeason = null
            txtSeriesStatus.text = if (sharedCatalogLoadError != null) {
                "⚠ Ortak kaynak kataloğu yüklenemedi."
            } else {
                "Dizi kaynağı henüz eklenmedi. Yönetici, yetkili M3U dosyasını katalogdaki 'series' türüyle ekleyebilir."
            }
            txtSeriesStatus.visibility = View.VISIBLE
            renderSeriesGrid(editSeriesSearch.text.toString())
            return
        }

        txtSeriesStatus.text = "⏳ Dizi kaynakları yükleniyor..."
        txtSeriesStatus.visibility = View.VISIBLE
        Thread {
            val loaded = mutableListOf<ProStreamEngine.StreamItem>()
            val failures = mutableListOf<String>()
            for (source in sources) {
                try {
                    loaded.addAll(loadM3uSourceItems(source.name, source.url, forceRefresh))
                } catch (error: Exception) {
                    failures.add(error.message ?: source.name)
                }
            }
            val shows = groupSeriesShows(loaded.distinctBy { it.url })
            mainHandler.post {
                val selectedTitle = selectedSeriesShow?.title
                allSeriesShows.clear()
                allSeriesShows.addAll(shows)
                selectedSeriesShow = shows.firstOrNull { it.title == selectedTitle }
                if (selectedSeriesShow == null) {
                    selectedSeriesSeason = null
                    seriesBrowseLevel = SeriesBrowseLevel.SHOWS
                }
                if (selectedSeriesCategory != "ALL" && shows.none { it.group == selectedSeriesCategory }) {
                    selectedSeriesCategory = "ALL"
                    btnSeriesCategory.text = "Tüm Türler ▾"
                }
                renderSeriesGrid(editSeriesSearch.text.toString())
                if (shows.isEmpty()) {
                    txtSeriesStatus.text = if (failures.isNotEmpty()) {
                        "⚠ Dizi kaynakları yüklenemedi. İnternet bağlantısını ve M3U bağlantılarını kontrol edin."
                    } else {
                        "⚠ Dizi listelerinde bölüm bulunamadı."
                    }
                    txtSeriesStatus.visibility = View.VISIBLE
                } else if (failures.isNotEmpty()) {
                    txtSeriesStatus.text = "⚠ Bazı dizi listeleri yüklenemedi; erişilebilenler gösteriliyor."
                    txtSeriesStatus.visibility = View.VISIBLE
                } else {
                    txtSeriesStatus.visibility = View.GONE
                }
            }
        }.start()
    }

    private fun groupSeriesShows(items: List<ProStreamEngine.StreamItem>): List<SeriesShow> {
        val turkishEpisodePattern = Regex("""(?i)(\d{1,2})\s*\.\s*Sezon\s*(\d{1,3})\s*\.\s*Bölüm""")
        val compactEpisodePattern = Regex("""(?i)\bS\s*(\d{1,2})\s*E\s*(\d{1,3})\b""")
        val episodeOnlyPattern = Regex("""(?i)(\d{1,3})\s*\.\s*Bölüm""")
        val ratingPrefixPattern = Regex("""^\s*\[\s*\d+(?:[.,]\d+)?\s*]\s*""")
        val groups = LinkedHashMap<String, MutableList<SeriesEpisode>>()
        val showTitles = HashMap<String, String>()
        val groupNames = HashMap<String, String>()
        val posters = HashMap<String, String>()
        for (item in items) {
            val explicitSeparator = item.name.indexOf("**")
            val explicitTitle = explicitSeparator >= 0
            val titlePart = if (explicitTitle) item.name.substring(0, explicitSeparator).trim() else item.name.trim()
            val episodePart = if (explicitTitle) item.name.substring(explicitSeparator + 2).trim() else item.name.trim()
            val compactMatch = compactEpisodePattern.find(episodePart) ?: compactEpisodePattern.find(item.name)
            val turkishMatch = turkishEpisodePattern.find(episodePart) ?: turkishEpisodePattern.find(item.name)
            val episodeOnlyMatch = episodeOnlyPattern.find(episodePart) ?: episodeOnlyPattern.find(item.name)

            val season: Int
            val episode: Int
            val match: MatchResult?
            val matchText: String
            when {
                compactMatch != null -> {
                    season = compactMatch.groupValues[1].toIntOrNull() ?: 1
                    episode = compactMatch.groupValues[2].toIntOrNull() ?: 1
                    match = compactMatch
                    matchText = episodePart.takeIf { compactEpisodePattern.containsMatchIn(it) } ?: item.name
                }
                turkishMatch != null -> {
                    season = turkishMatch.groupValues[1].toIntOrNull() ?: 1
                    episode = turkishMatch.groupValues[2].toIntOrNull() ?: 1
                    match = turkishMatch
                    matchText = episodePart.takeIf { turkishEpisodePattern.containsMatchIn(it) } ?: item.name
                }
                episodeOnlyMatch != null -> {
                    season = 1
                    episode = episodeOnlyMatch.groupValues[1].toIntOrNull() ?: 1
                    match = episodeOnlyMatch
                    matchText = episodePart.takeIf { episodeOnlyPattern.containsMatchIn(it) } ?: item.name
                }
                else -> {
                    season = 1
                    episode = 0
                    match = null
                    matchText = episodePart
                }
            }

            val titleFromName = (if (item.titleMissing) {
                ""
            } else if (explicitTitle) {
                titlePart
            } else if (match != null) {
                val titleEnd = match.range.first
                item.name.substring(0, titleEnd).trim()
            } else {
                ""
            }).replace(ratingPrefixPattern, "").trim().trimEnd('-', '–', '—', ':', '|').trim()
            val group = item.group.trim().takeIf { it.isNotEmpty() && it != "Genel" }
                ?: item.sourceName.trim()
            val showTitle = titleFromName.ifEmpty { group }.ifEmpty { item.name.trim() }
            if (showTitle.isEmpty()) continue
            val key = showTitle.lowercase(Locale.ROOT)
            val resolvedEpisode = if (episode > 0) episode else (groups[key]?.count { it.season == season } ?: 0) + 1
            val trailingLabel = match?.let { matchResult ->
                matchText.substring(matchResult.range.last + 1)
                    .trim()
                    .trimStart('-', '–', '—', ':', '|')
                    .trim()
            }.orEmpty()
            val label = trailingLabel.ifEmpty {
                if (match == null && !item.titleMissing) item.name.trim() else "$resolvedEpisode. Bölüm"
            }
            groups.getOrPut(key) { mutableListOf() }.add(SeriesEpisode(item, season, resolvedEpisode, label))
            showTitles.putIfAbsent(key, showTitle)
            groupNames.putIfAbsent(key, group.ifEmpty { showTitle })
            if (item.logo.isNotBlank()) posters.putIfAbsent(key, item.logo)
        }
        return groups.map { (key, episodes) ->
            SeriesShow(
                title = showTitles[key].orEmpty(),
                poster = posters[key].orEmpty(),
                group = groupNames[key].orEmpty(),
                episodes = episodes.sortedWith(compareBy<SeriesEpisode> { it.season }.thenBy { it.episode })
            )
        }.sortedBy { it.title.lowercase(Locale.ROOT) }
    }

    private fun renderSeriesGrid(query: String) {
        val normalized = query.trim().lowercase(Locale("tr"))
        visibleSeriesShows.clear()
        visibleSeriesShows.addAll(allSeriesShows.filter { show ->
            (selectedSeriesCategory == "ALL" || show.group == selectedSeriesCategory) &&
                (normalized.isEmpty() ||
                    show.title.lowercase(Locale("tr")).contains(normalized) ||
                    show.group.lowercase(Locale("tr")).contains(normalized))
        })

        seriesGridItems.clear()
        val selectedShow = selectedSeriesShow
        when (seriesBrowseLevel) {
            SeriesBrowseLevel.SHOWS -> visibleSeriesShows.forEach {
                seriesGridItems.add(SeriesBrowserEntry.ShowFolder(it))
            }
            SeriesBrowseLevel.SEASONS -> selectedShow?.episodes
                ?.groupBy { it.season }
                ?.toSortedMap()
                ?.forEach { (season, episodes) ->
                    val seasonLabel = "$season. sezon"
                    if (normalized.isEmpty() || seasonLabel.contains(normalized)) {
                        seriesGridItems.add(SeriesBrowserEntry.SeasonFolder(season, episodes))
                    }
                }
            SeriesBrowseLevel.EPISODES -> selectedShow?.episodes
                ?.filter { it.season == selectedSeriesSeason }
                ?.filter { normalized.isEmpty() || it.label.lowercase(Locale("tr")).contains(normalized) }
                ?.sortedBy { it.episode }
                ?.forEach { seriesGridItems.add(SeriesBrowserEntry.EpisodeItem(it)) }
        }

        if (seriesAdapter == null) {
            seriesAdapter = object : ArrayAdapter<SeriesBrowserEntry>(
                context,
                R.layout.item_series_card,
                seriesGridItems
            ) {
                override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                    val view = convertView
                        ?: LayoutInflater.from(context).inflate(R.layout.item_series_card, parent, false)
                    val pack = currentPack()
                    val entry = seriesGridItems[position]
                    val root = view.findViewById(R.id.seriesCardRoot) as LinearLayout
                    val poster = view.findViewById(R.id.imgSeriesPoster) as ImageView
                    val badge = view.findViewById(R.id.txtSeriesBadge) as TextView
                    val title = view.findViewById(R.id.txtSeriesCardTitle) as TextView
                    val subtitle = view.findViewById(R.id.txtSeriesCardSubtitle) as TextView
                    root.background = ThemeEngine.roundedBox(context, pack.cardBg, pack.cardBorder, 10f)
                    title.setTextColor(pack.textPrimary)
                    subtitle.setTextColor(pack.textSecondary)
                    when (entry) {
                        is SeriesBrowserEntry.ShowFolder -> {
                            bindSeriesPoster(poster, entry.show.poster)
                            badge.text = "DİZİ"
                            title.text = entry.show.title
                            val seasons = entry.show.episodes.map { it.season }.distinct().size
                            subtitle.text = "$seasons sezon • ${entry.show.episodes.size} bölüm"
                        }
                        is SeriesBrowserEntry.SeasonFolder -> {
                            bindSeriesPoster(
                                poster,
                                entry.episodes.firstOrNull { it.item.logo.isNotBlank() }?.item?.logo.orEmpty()
                            )
                            badge.text = "SEZON"
                            title.text = "${entry.season}. Sezon"
                            subtitle.text = "${entry.episodes.size} bölüm"
                        }
                        is SeriesBrowserEntry.EpisodeItem -> {
                            bindSeriesPoster(poster, entry.episode.item.logo)
                            badge.text = "BÖLÜM"
                            title.text = entry.episode.label
                            subtitle.text = "${entry.episode.season}. Sezon • ${entry.episode.episode}. Bölüm"
                        }
                    }
                    return view
                }
            }
            gridSeries.adapter = seriesAdapter
        } else {
            seriesAdapter?.notifyDataSetChanged()
        }

        btnSeriesBack.visibility = if (selectedShow == null) View.GONE else View.VISIBLE
        btnSeriesBack.text = if (seriesBrowseLevel == SeriesBrowseLevel.EPISODES) "← Sezonlar" else "← Diziler"
        btnSeriesCategory.visibility = if (seriesBrowseLevel == SeriesBrowseLevel.SHOWS) View.VISIBLE else View.GONE
        btnSeriesCategory.text = if (selectedSeriesCategory == "ALL") {
            "📺 Tüm Türler ▾"
        } else {
            "${selectedSeriesCategory.take(32)} ▾"
        }
        txtSelectedSeriesTitle.text = when {
            selectedShow == null -> "Tüm Diziler"
            seriesBrowseLevel == SeriesBrowseLevel.SEASONS -> selectedShow.title
            seriesBrowseLevel == SeriesBrowseLevel.EPISODES -> "${selectedShow.title} • ${selectedSeriesSeason}. Sezon"
            else -> "Tüm Diziler"
        }
    }

    private fun bindSeriesPoster(imageView: ImageView, imageUrl: String) {
        Glide.with(imageView).clear(imageView)
        imageView.setImageDrawable(AppIcons.createIcon(context, "series"))
        if (imageUrl.isBlank()) return
        Glide.with(imageView)
            .load(imageUrl)
            .centerCrop()
            .override(168, 216)
            .dontAnimate()
            .diskCacheStrategy(DiskCacheStrategy.AUTOMATIC)
            .into(imageView)
    }

    private fun selectSeriesShow(show: SeriesShow) {
        selectedSeriesShow = show
        selectedSeriesSeason = null
        seriesBrowseLevel = SeriesBrowseLevel.SEASONS
        editSeriesSearch.text.clear()
        renderSeriesGrid("")
        gridSeries.setSelection(0)
    }

    private fun openSeriesEntry(entry: SeriesBrowserEntry) {
        when (entry) {
            is SeriesBrowserEntry.ShowFolder -> {
                selectSeriesShow(entry.show)
            }
            is SeriesBrowserEntry.SeasonFolder -> {
                selectedSeriesSeason = entry.season
                seriesBrowseLevel = SeriesBrowseLevel.EPISODES
                renderSeriesGrid("")
                gridSeries.setSelection(0)
            }
            is SeriesBrowserEntry.EpisodeItem -> playFilmItem(entry.episode.item, isSeries = true)
        }
    }

    private fun navigateBackSeriesFolder() {
        when (seriesBrowseLevel) {
            SeriesBrowseLevel.SHOWS -> handleGlobalBack()
            SeriesBrowseLevel.EPISODES -> {
                seriesBrowseLevel = SeriesBrowseLevel.SEASONS
                selectedSeriesSeason = null
                renderSeriesGrid("")
            }
            SeriesBrowseLevel.SEASONS -> {
                seriesBrowseLevel = SeriesBrowseLevel.SHOWS
                selectedSeriesShow = null
                selectedSeriesSeason = null
                renderSeriesGrid(editSeriesSearch.text.toString())
            }
        }
    }

    private fun showSeriesCategoryPicker() {
        val categories = allSeriesShows.map { it.group }.filter { it.isNotBlank() }.distinct().sorted()
        val options = listOf("Tüm Türler") + categories
        showInRootListPicker("Dizi Türü / Grubu", options) { which ->
            selectedSeriesCategory = if (which == 0) "ALL" else categories[which - 1]
            btnSeriesCategory.text = if (selectedSeriesCategory == "ALL") {
                "Tüm Türler ▾"
            } else {
                "${selectedSeriesCategory.take(32)} ▾"
            }
            renderSeriesGrid(editSeriesSearch.text.toString())
        }
    }

    private fun showFilmCategoryPicker() {
        val cats = LinkedHashSet<String>()
        cats.add("Tüm Türler")
        for (f in allFilms) if (f.group.isNotBlank()) cats.add(f.group)
        val items = cats.toList()
        showInRootListPicker("🎬 Film Türü Seçin", items) { which ->
            selectedFilmCategory = if (which == 0) "ALL" else items[which]
            btnFilmCategory.text = if (selectedFilmCategory == "ALL") "🎬 Tüm Türler ▾" else "🎬 $selectedFilmCategory ▾"
            filterFilms(editFilmSearch.text.toString())
        }
    }

    private fun filterFilms(query: String) {
        val q = query.trim().lowercase(Locale("tr"))
        filteredFilms.clear()
        for (f in allFilms) {
            val catOk = selectedFilmCategory == "ALL" || f.group.equals(selectedFilmCategory, ignoreCase = true)
            val qOk = q.isEmpty() || f.name.lowercase(Locale("tr")).contains(q)
            if (catOk && qOk) filteredFilms.add(f)
        }
        if (filmAdapter == null) {
            filmAdapter = object : ArrayAdapter<ProStreamEngine.StreamItem>(context, R.layout.item_film_card, filteredFilms) {
                override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                    val view = convertView ?: LayoutInflater.from(context).inflate(R.layout.item_film_card, parent, false)
                    val pack = currentPack()
                    val item = filteredFilms[position]
                    val cardRoot = view.findViewById(R.id.filmCardRoot) as LinearLayout
                    val imgPoster = view.findViewById(R.id.imgFilmPoster) as ImageView
                    val txtBadge = view.findViewById(R.id.txtFilmBadge) as TextView
                    val txtTitle = view.findViewById(R.id.txtFilmTitle) as TextView
                    val txtGroup = view.findViewById(R.id.txtFilmGroup) as TextView

                    cardRoot.background = ThemeEngine.roundedBox(context, pack.cardBg, pack.cardBorder, 10f)
                    txtTitle.setTextColor(pack.textPrimary)
                    txtGroup.setTextColor(pack.textSecondary)
                    txtTitle.text = item.name
                    txtGroup.text = item.group
                    txtBadge.text = if (item.group.isNotEmpty()) item.group.take(10) else "HD"

                    Glide.with(imgPoster).clear(imgPoster)
                    imgPoster.setImageDrawable(AppIcons.createIcon(context, "films"))
                    if (item.logo.isNotEmpty()) {
                        try {
                            Glide.with(imgPoster)
                                .load(item.logo)
                                .override(240, 360)
                                .dontAnimate()
                                .diskCacheStrategy(DiskCacheStrategy.AUTOMATIC)
                                .into(imgPoster)
                        }
                        catch (_: Throwable) { imgPoster.setImageDrawable(AppIcons.createIcon(context, "films")) }
                    } else {
                        imgPoster.setImageDrawable(AppIcons.createIcon(context, "films"))
                    }
                    return view
                }
            }
            gridFilms.adapter = filmAdapter
        } else {
            filmAdapter?.notifyDataSetChanged()
        }
    }

    private fun ensureFilmPlayer(): ExoPlayer {
        filmPlayer?.let { return it }
        val p = ProStreamEngine.createFastPlayer(context, filmHttpFactory)
        p.addListener(object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                val item = currentFilmItem ?: return
                if (!filmTriedHls) {
                    filmTriedHls = true
                    startFilmAttempt(item, forceHls = true)
                } else {
                    val mediaType = if (isSeriesPlayback) "Bölüm" else "Film"
                    Toast.makeText(context, "$mediaType açılamadı: ${item.name}", Toast.LENGTH_SHORT).show()
                }
            }
        })
        filmPlayerView.player = p
        filmPlayer = p
        return p
    }

    private fun playFilmItem(item: ProStreamEngine.StreamItem, isSeries: Boolean = false) {
        isSeriesPlayback = isSeries
        moveFilmPlayerTo(if (isSeries) panelSeries else panelFilms)
        currentFilmItem = item
        txtFilmPlayingTitle.text = "${if (isSeries) "📺" else "🎬"} ${item.name}"
        syncVolumeUi()
        workspaceTopBar.visibility = View.GONE; topBarDivider.visibility = View.GONE
        setWorkspaceSidebarVisible(false)
        filmBrowserLayout.visibility = if (isSeries) View.VISIBLE else View.GONE
        seriesBrowserLayout.visibility = if (isSeries) View.GONE else View.VISIBLE
        filmPlayerContainer.visibility = View.VISIBLE
        filmTopOverlay.visibility = View.VISIBLE
        filmPlayerView.showController()
        carMediaSession?.updatePlayback(true, item.name, "${if (isSeries) "Diziler" else "Sinema"} • ${item.group}")

        val hls = ProStreamEngine.looksHls(item.url)
        filmTriedHls = hls
        startFilmAttempt(item, forceHls = hls)
    }

    private fun moveFilmPlayerTo(target: ViewGroup) {
        val currentParent = filmPlayerContainer.parent as? ViewGroup
        if (currentParent === target) return
        currentParent?.removeView(filmPlayerContainer)
        target.addView(
            filmPlayerContainer,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )
    }

    private fun startFilmAttempt(item: ProStreamEngine.StreamItem, forceHls: Boolean) {
        filmHttpFactory.setUserAgent(item.userAgent.ifEmpty { ProStreamEngine.DEFAULT_UA })
        val headers = HashMap<String, String>()
        if (item.referer.isNotEmpty()) headers["Referer"] = item.referer
        filmHttpFactory.setDefaultRequestProperties(headers)
        val p = ensureFilmPlayer()
        p.setMediaSource(ProStreamEngine.buildMediaSource(context, filmHttpFactory, item.url, forceHls))
        p.prepare()
        p.play()
    }

    private fun closeFilmPlayer() {
        filmPlayer?.stop(); filmPlayer?.clearMediaItems()
        carMediaSession?.setInactive()
        filmPlayerContainer.visibility = View.GONE
        if (isSeriesPlayback) {
            moveFilmPlayerTo(panelFilms)
            seriesBrowserLayout.visibility = View.VISIBLE
            panelSeries.visibility = View.VISIBLE
        } else {
            moveFilmPlayerTo(panelFilms)
            filmBrowserLayout.visibility = View.VISIBLE
        }
        isSeriesPlayback = false
        workspaceTopBar.visibility = View.VISIBLE; topBarDivider.visibility = View.VISIBLE
        setWorkspaceSidebarVisible(false)
        btnToggleSidebar.visibility = View.VISIBLE
    }

    // =========================================================
    // RENKLİ & HAREKETLİ CANLI RADYO MODÜLÜ
    // =========================================================
    private fun blendDark(color: Int, keepRatio: Float): Int {
        val r = (Color.red(color) * keepRatio).toInt().coerceIn(0, 255)
        val g = (Color.green(color) * keepRatio).toInt().coerceIn(0, 255)
        val b = (Color.blue(color) * keepRatio).toInt().coerceIn(0, 255)
        return Color.rgb(r, g, b)
    }

    private fun loadRadioFavorites() {
        val jsonStr = getProfilePrefs().getString("favorite_radios_json", null)
        favoriteRadioUrls.clear()
        if (jsonStr != null) {
            try {
                val arr = JSONArray(jsonStr)
                for (i in 0 until arr.length()) favoriteRadioUrls.add(arr.getString(i))
            } catch (_: Exception) {}
        }
    }

    private fun saveRadioFavorites() {
        val arr = JSONArray()
        for (u in favoriteRadioUrls) arr.put(u)
        getProfilePrefs().edit().putString("favorite_radios_json", arr.toString()).apply()
    }

    private fun toggleRadioFavorite(station: ProStreamEngine.StreamItem) {
        if (!favoriteRadioUrls.remove(station.url)) {
            favoriteRadioUrls.add(station.url)
            Toast.makeText(context, "⭐ ${station.name} favorilere eklendi!", Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(context, "${station.name} favorilerden çıkarıldı.", Toast.LENGTH_SHORT).show()
        }
        saveRadioFavorites()
        updateRadioFavButton()
        filterRadios(editRadioSearch.text.toString())
    }

    private fun updateRadioFavButton() {
        val st = currentRadioItem
        if (st != null && favoriteRadioUrls.contains(st.url)) {
            btnRadioFav.text = "★"; btnRadioFav.setTextColor(0xFFF59E0B.toInt())
        } else {
            btnRadioFav.text = "☆"; btnRadioFav.setTextColor(currentPack().textPrimary)
        }
    }

    private fun showRadioPanel() {
        stopAllBackgroundMedia()
        setWorkspaceSidebarVisible(false)
        syncVolumeUi()
        animateSmoothEntry(panelRadio)
        fetchSharedRadios(forceRefresh = false)
        filterRadios(editRadioSearch.text.toString())
        if (filteredRadios.isNotEmpty()) {
            val lastUrl = getProfilePrefs().getString("last_radio_url", "") ?: ""
            val idx = if (lastUrl.isNotEmpty()) filteredRadios.indexOfFirst { it.url == lastUrl } else 0
            playRadioAt(if (idx >= 0) idx else 0)
        }
    }

    private fun showRadioCategoryPicker() {
        val cats = LinkedHashSet<String>()
        cats.add("Tüm kanallar")
        cats.add("⭐ Favoriler")
        for (r in allRadios) if (r.group.isNotBlank()) cats.add(r.group)
        val items = cats.toList()
        showInRootListPicker("📻 Radyo Kategorisi", items) { which ->
            selectedRadioCategory = when (which) {
                0 -> "ALL"
                1 -> "FAV"
                else -> items[which]
            }
            btnRadioCategory.text = "${items[which]} ▾"
            filterRadios(editRadioSearch.text.toString())
        }
    }

    private fun filterRadios(query: String) {
        val q = query.trim().lowercase(Locale("tr"))
        val matched = allRadios.filter { st ->
            val catOk = when (selectedRadioCategory) {
                "ALL" -> true
                "FAV" -> favoriteRadioUrls.contains(st.url)
                else -> st.group.equals(selectedRadioCategory, ignoreCase = true)
            }
            val qOk = q.isEmpty() || st.name.lowercase(Locale("tr")).contains(q)
            catOk && qOk
        }.sortedByDescending { favoriteRadioUrls.contains(it.url) }

        filteredRadios.clear()
        filteredRadios.addAll(matched)
        currentRadioIndex = filteredRadios.indexOfFirst { it.url == currentRadioItem?.url }

        if (radioAdapter == null) {
            radioAdapter = object : ArrayAdapter<ProStreamEngine.StreamItem>(context, R.layout.item_radio_card, filteredRadios) {
                override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                    val view = convertView ?: LayoutInflater.from(context).inflate(R.layout.item_radio_card, parent, false)
                    val pack = currentPack()
                    val item = filteredRadios[position]
                    val cardBox = view.findViewById(R.id.radioCardBox) as FrameLayout
                    val txtBadge = view.findViewById(R.id.txtRadioBadge) as TextView
                    val liveDot = view.findViewById(R.id.viewRadioLiveDot) as View
                    val imgLogo = view.findViewById(R.id.imgRadioCardLogo) as ImageView
                    val txtCenter = view.findViewById(R.id.txtRadioCardCenter) as TextView
                    val btnFav = view.findViewById(R.id.btnRadioCardFav) as TextView
                    val txtTitle = view.findViewById(R.id.txtRadioCardTitle) as TextView

                    val isPlaying = currentRadioItem?.url == item.url
                    val colors = RadioCatalog.cardGradient(item.name, position)
                    cardBox.background = makeGradientRect(
                        startColor = colors[0],
                        endColor = colors[1],
                        radiusDp = 14f,
                        strokeColor = if (isPlaying) 0xFF34D399.toInt() else 0x33FFFFFF,
                        strokeDp = if (isPlaying) 2 else 1
                    )
                    txtBadge.background = ThemeEngine.roundedBox(context, 0xEEFFFFFF.toInt(), 0xEEFFFFFF.toInt(), 8f)
                    txtBadge.text = "RADYO"

                    if (isPlaying) {
                        liveDot.visibility = View.VISIBLE
                        liveDot.background = makeCircleDrawable(0xFF22C55E.toInt(), 0xFFFFFFFF.toInt(), 1)
                    } else {
                        liveDot.visibility = View.GONE
                    }

                    Glide.with(imgLogo).clear(imgLogo)
                    imgLogo.setImageDrawable(null)
                    if (item.logo.isNotEmpty()) {
                        imgLogo.visibility = View.VISIBLE
                        txtCenter.visibility = View.GONE
                        try {
                            Glide.with(imgLogo)
                                .load(item.logo)
                                .override(128, 128)
                                .dontAnimate()
                                .diskCacheStrategy(DiskCacheStrategy.AUTOMATIC)
                                .into(imgLogo)
                        }
                        catch (_: Throwable) { imgLogo.visibility = View.GONE; txtCenter.visibility = View.VISIBLE }
                    } else {
                        imgLogo.visibility = View.GONE
                        txtCenter.visibility = View.VISIBLE
                        txtCenter.text = item.name
                    }

                    txtTitle.text = item.name
                    txtTitle.setTextColor(if (isPlaying) 0xFF34D399.toInt() else pack.textPrimary)

                    val fav = favoriteRadioUrls.contains(item.url)
                    btnFav.text = if (fav) "★" else "☆"
                    btnFav.setTextColor(if (fav) 0xFFFDE047.toInt() else 0xDDFFFFFF.toInt())
                    btnFav.setOnClickListener { toggleRadioFavorite(item) }
                    return view
                }
            }
            gridRadioStations.adapter = radioAdapter
        } else {
            radioAdapter?.notifyDataSetChanged()
        }
    }

    private fun ensureRadioPlayer(): ExoPlayer {
        radioPlayer?.let { return it }
        val p = ProStreamEngine.createFastPlayer(context, radioHttpFactory)
        p.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                when (state) {
                    Player.STATE_BUFFERING -> {
                        txtRadioStatus.text = "⏳ BAĞLANIYOR..."
                        radioWaveView.setPlaying(false)
                    }
                    Player.STATE_READY -> {
                        val grp = (currentRadioItem?.group ?: "RADYOLAR").uppercase(Locale("tr"))
                        txtRadioStatus.text = "• CANLI YAYIN • $grp"
                        btnRadioPlayPause.text = "⏸"
                        radioWaveView.setPlaying(true)
                        currentRadioItem?.let { carMediaSession?.updatePlayback(true, it.name, "Radyo • ${it.group}") }
                    }
                    Player.STATE_ENDED -> {
                        txtRadioStatus.text = "● YAYIN DURDU"
                        btnRadioPlayPause.text = "▶"
                        radioWaveView.setPlaying(false)
                    }
                }
            }
            override fun onPlayerError(error: PlaybackException) {
                txtRadioStatus.text = "⚠ İSTASYON AÇILAMADI"
                btnRadioPlayPause.text = "▶"
                radioWaveView.setPlaying(false)
            }
        })
        radioPlayer = p
        return p
    }

    private fun playRadioAt(pos: Int) {
        if (pos !in filteredRadios.indices) return
        currentRadioIndex = pos
        val st = filteredRadios[pos]
        currentRadioItem = st
        getProfilePrefs().edit().putString("last_radio_url", st.url).apply()
        radioAdapter?.notifyDataSetChanged()
        gridRadioStations.post {
            if (currentRadioItem?.url == st.url) {
                gridRadioStations.setSelection(pos)
                gridRadioStations.smoothScrollToPosition(pos)
            }
        }

        val colors = RadioCatalog.cardGradient(st.name, pos)
        radioNowCard.background = makeGradientRect(
            startColor = blendDark(colors[0], 0.55f),
            endColor = 0xFF090D16.toInt(),
            radiusDp = 18f,
            strokeColor = colors[0],
            strokeDp = 1
        )
        radioEmblemBox.background = makeGradientRect(
            startColor = colors[0],
            endColor = colors[1],
            radiusDp = 18f,
            strokeColor = 0x88FFFFFF.toInt(),
            strokeDp = 2
        )
        txtRadioEmblem.text = RadioCatalog.emblemText(st.name)
        radioWaveView.setWaveColors(0xFF34D399.toInt(), colors[0])

        txtRadioTopName.text = st.name
        txtRadioNowName.text = st.name
        txtRadioNowGroup.text = st.group
        txtRadioStatus.text = "⏳ BAĞLANIYOR..."
        btnRadioPlayPause.text = "⏸"
        updateRadioFavButton()
        radioAdapter?.notifyDataSetChanged()
        carMediaSession?.updatePlayback(true, st.name, "Radyo • ${st.group}")

        radioHttpFactory.setUserAgent(st.userAgent.ifEmpty { ProStreamEngine.DEFAULT_UA })
        val headers = HashMap<String, String>()
        if (st.referer.isNotEmpty()) headers["Referer"] = st.referer
        radioHttpFactory.setDefaultRequestProperties(headers)
        val p = ensureRadioPlayer()
        val hls = ProStreamEngine.looksHls(st.url)
        p.setMediaSource(ProStreamEngine.buildMediaSource(context, radioHttpFactory, st.url, hls))
        p.prepare()
        p.play()
    }

    private fun zapRadio(step: Int) {
        if (filteredRadios.isEmpty()) return
        val next = if (currentRadioIndex < 0) 0 else (currentRadioIndex + step + filteredRadios.size) % filteredRadios.size
        playRadioAt(next)
    }

    // =========================================================
    // EKRAN YANSITMA
    // =========================================================
    private fun setupMirrorSurface() {
        mirrorSurfaceView.holder.addCallback(object : SurfaceHolder.Callback {
            override fun surfaceCreated(holder: SurfaceHolder) {
                if (!isPhoneDevice && ScreenMirrorManager.isRunning()) {
                    ScreenMirrorManager.attachSurface(
                        holder.surface, mirrorSurfaceView.width, mirrorSurfaceView.height,
                        context.resources.displayMetrics.densityDpi
                    )
                }
            }
            override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
                if (!isPhoneDevice && ScreenMirrorManager.isRunning()) {
                    ScreenMirrorManager.attachSurface(holder.surface, width, height, context.resources.displayMetrics.densityDpi)
                }
            }
            override fun surfaceDestroyed(holder: SurfaceHolder) { ScreenMirrorManager.detachSurface() }
        })
    }

    private fun showMirrorPanel() {
        stopAllBackgroundMedia()
        btnToggleSidebar.visibility = View.VISIBLE
        animateSmoothEntry(panelMirror)
        refreshMirrorUi()
    }

    fun refreshMirrorUi() {
        if (isPhoneDevice) {
            mirrorSurfaceView.visibility = View.GONE; mirrorPhoneInfoCard.visibility = View.VISIBLE
            txtMirrorStatus.text = if (ScreenMirrorManager.isRunning()) "🟢 Araç Ekranına Yansıtılıyor" else "📲 Ekran Yansıtma Hazır"
        } else {
            mirrorPhoneInfoCard.visibility = View.GONE; mirrorSurfaceView.visibility = View.VISIBLE
            if (ScreenMirrorManager.isRunning()) {
                txtMirrorStatus.text = "🟢 Canlı Ekran Yansıtma Aktif"
                if (mirrorSurfaceView.holder.surface.isValid) {
                    ScreenMirrorManager.attachSurface(
                        mirrorSurfaceView.holder.surface, mirrorSurfaceView.width, mirrorSurfaceView.height,
                        context.resources.displayMetrics.densityDpi
                    )
                }
            } else txtMirrorStatus.text = "📲 Telefondan 'Yansıtmayı Başlat'a dokunun"
        }
    }

    // =========================================================
    // PRO CANLI TV (M3U) & IPTV OYNATICI (XTREAM) — TAMAMEN AYRI
    // =========================================================
    private fun cycleQualityMode() {
        val curIdx = qualityOptions.indexOf(selectedMaxQuality).coerceAtLeast(0)
        selectedMaxQuality = qualityOptions[(curIdx + 1) % qualityOptions.size]
        getProfilePrefs().edit().putInt("tv_max_quality", selectedMaxQuality).apply()
        updateQualityLabel()
        refreshPlayerPrefsUi()
        exoPlayer?.let { ProStreamEngine.applyQuality(it, selectedMaxQuality, forceLowestForFastStart = false) }
        Toast.makeText(context, "Çözünürlük: ${qualityLabelText()}", Toast.LENGTH_SHORT).show()
    }

    private fun qualityLabelText(): String = if (selectedMaxQuality == 0) "Otomatik" else "${selectedMaxQuality}p"

    private fun updateQualityLabel() { btnQualityMode.text = "Çözünürlük: ${qualityLabelText()}" }

    private fun toggleTvFullscreen(full: Boolean) {
        isFullscreen = full
        val vis = if (full) View.GONE else View.VISIBLE
        workspaceTopBar.visibility = vis; topBarDivider.visibility = vis
        setWorkspaceSidebarVisible(!full && currentAppId != "settings" && currentAppId != "tv" &&
            currentAppId != "iptv" && currentAppId != "films" && currentAppId != "series")
        tvTopBar.visibility = vis
        playerBottomBar.visibility = vis
        tvManosBottomBar.visibility = vis
        channelListPanel.visibility = if (full) View.GONE else if (isChannelListVisible) View.VISIBLE else View.GONE
        btnExitFullscreen.visibility = if (full) View.VISIBLE else View.GONE
        btnTvHomeFullscreen.visibility = if (full) View.VISIBLE else View.GONE
        applyPreviewRounding(!full)
        val pad = if (full) 0 else dp(8)
        panelTv.setPadding(pad, pad, pad, pad)
        if (full) {
            playerView.resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FILL
            showFullscreenHud()
        } else {
            applyResizeModeUi()
            hideFullscreenHud()
        }
    }

    private fun showFullscreenHud() {
        if (!isFullscreen) return
        if (carKeyboard.visibility == View.VISIBLE || editChannelSearch.hasFocus()) {
            hideFullscreenHud()
            return
        }
        syncVolumeUi()
        updateFullscreenHud()
        btnExitFullscreen.visibility = View.VISIBLE
        btnTvHomeFullscreen.visibility = View.VISIBLE
        tvFullscreenHud.visibility = View.VISIBLE
        mainHandler.removeCallbacks(hideHudRunnable)
        mainHandler.postDelayed(hideHudRunnable, 4500)
    }

    private fun hideFullscreenHud() {
        mainHandler.removeCallbacks(hideHudRunnable)
        tvFullscreenHud.visibility = View.GONE
        btnExitFullscreen.visibility = if (isFullscreen) View.VISIBLE else View.GONE
        btnTvHomeFullscreen.visibility = View.GONE
    }

    private fun updateFullscreenHud() {
        val ch = currentPlayingChannel ?: return
        txtHudTitle.text = ch.name
        val resPart = if (liveResolutionText.isNotEmpty()) "$liveResolutionText • " else ""
        txtHudMeta.text = "${ch.group} • ${resPart}Yayında (${qualityLabelText()})"
        btnHudFav.text = if (isFavorite(ch.url)) "★ Fav" else "☆ Fav"
    }

    private fun zapChannel(step: Int) {
        if (filteredChannels.isEmpty()) return
        val nextIdx = if (currentChannelIndex < 0) 0 else (currentChannelIndex + step + filteredChannels.size) % filteredChannels.size
        playChannelAt(nextIdx)
    }

    private fun showTvPanel(isIptvMode: Boolean) {
        val canKeepTvPlayback =
            currentPlayingChannel != null &&
                isIptvActiveMode == isIptvMode &&
                (exoPlayer?.mediaItemCount ?: 0) > 0
        stopAllBackgroundMedia()
        if (!canKeepTvPlayback) {
            exoPlayer?.stop()
            exoPlayer?.clearMediaItems()
            currentPlayingChannel = null
            currentChannelIndex = -1
            resumeTvAfterNavigation = false
        }
        isIptvActiveMode = isIptvMode
        setWorkspaceSidebarVisible(false)
        animateSmoothEntry(panelTv)
        refreshAppNameUi()

        btnQuickAddIptv.text = if (isIptvMode) "+ Xtream" else "+ M3U"
        editChannelSearch.setText("")
        selectedCategory = "ALL"
        btnCategoryFilter.text = "Tüm kanallar ▾"

        allChannels.clear()
        filteredChannels.clear()
        updateCurrentFavButton()

        val sourceList = activePlaylists()
        if (isIptvMode && sourceList.isEmpty()) {
            currentPlaylistIndex = 0
            txtNowPlaying.text = "🔑 Kayıtlı Xtream IPTV Hesabı Yok"
            buildPlaylistChips()
            filterChannels("", preserveScroll = false)
            showInRootDialog(
                "🔑 Xtream IPTV Hesabı Ekle",
                "IPTV Oynatıcı yalnızca Sunucu + Kullanıcı Adı + Şifre ile eklediğiniz Xtream IPTV aboneliklerinizi oynatır (Canlı TV'den ayrıdır).\n\nŞimdi bir Xtream IPTV hesabı eklemek ister misiniz?",
                actions = listOf(
                    "Xtream Hesabı Ekle" to { openSettingsWithTab(1) },
                    "Daha Sonra" to {}
                )
            )
            return
        }

        val targetIdx = if (isIptvMode && pendingIptvAccountIndex in sourceList.indices) {
            val pick = pendingIptvAccountIndex
            pendingIptvAccountIndex = -1
            pick
        } else {
            0
        }
        currentPlaylistIndex = targetIdx
        buildPlaylistChips()
        if (sourceList.isNotEmpty()) {
            fetchSinglePlaylist(targetIdx)
        } else {
            txtNowPlaying.text = "📡 M3U Listesi Ekli Değil"
            filterChannels("", preserveScroll = false)
        }

        if (tvStartFullscreen) {
            toggleTvFullscreen(true)
        }
        if (canKeepTvPlayback && resumeTvAfterNavigation) {
            exoPlayer?.play()
            mainHandler.removeCallbacks(restoreQualityRunnable)
            mainHandler.postDelayed(restoreQualityRunnable, 2500)
            currentPlayingChannel?.let {
                val prefix = if (isIptvActiveMode) "IPTV" else "Canlı TV"
                carMediaSession?.updatePlayback(true, it.name, "$prefix • ${it.group}")
            }
            resumeTvAfterNavigation = false
        }
    }

    private fun ensureExoPlayer(): ExoPlayer {
        exoPlayer?.let { return it }
        val p = ProStreamEngine.createFastPlayer(context, tvHttpFactory)
        p.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_READY) {
                    hideZappingOverlay()
                    mainHandler.removeCallbacks(restoreQualityRunnable)
                    mainHandler.postDelayed(restoreQualityRunnable, 2500)
                    currentPlayingChannel?.let { ch ->
                        if (!typeSaved) {
                            typeSaved = true
                            getProfilePrefs().edit().putString("st_${ch.url.hashCode()}", if (usingHls) "h" else "a").apply()
                        }
                        updateNowPlayingHeader()
                        val prefix = if (isIptvActiveMode) "IPTV" else "Canlı TV"
                        carMediaSession?.updatePlayback(true, ch.name, "$prefix • ${ch.group}")
                        if (isFullscreen) updateFullscreenHud()
                    }
                } else if (state == Player.STATE_ENDED) {
                    hideZappingOverlay()
                }
            }

            override fun onVideoSizeChanged(videoSize: VideoSize) {
                if (videoSize.width > 0 && videoSize.height > 0) {
                    liveResolutionText = "${videoSize.width}×${videoSize.height}"
                    updateNowPlayingHeader()
                    if (isFullscreen) updateFullscreenHud()
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                val ch = currentPlayingChannel ?: return
                if (!triedHls) { triedHls = true; startStreamAttempt(ch, forceHls = true); return }
                if (!triedFallbackUa) { triedFallbackUa = true; startStreamAttempt(ch, forceHls = false); return }
                hideZappingOverlay()
                txtNowPlaying.text = "⚠ Açılamadı • ${ch.name}"
                Toast.makeText(context, "Yayın açılamadı: ${ch.name}", Toast.LENGTH_SHORT).show()
            }
        })
        playerView.player = p
        exoPlayer = p
        return p
    }

    private fun updateNowPlayingHeader() {
        val ch = currentPlayingChannel ?: return
        val resPart = if (liveResolutionText.isNotEmpty()) "  •  $liveResolutionText" else ""
        txtNowPlaying.text = "${ch.name}$resPart"
    }

    private fun playChannelAt(position: Int) {
        if (position !in filteredChannels.indices) return
        currentChannelIndex = position
        val selectedUrl = filteredChannels[position].url
        channelAdapter?.notifyDataSetChanged()
        listIptvChannels.post {
            val currentPosition = filteredChannels.indexOfFirst { it.url == selectedUrl }
            if (currentPosition >= 0 && currentPlayingChannel?.url == selectedUrl) {
                listIptvChannels.setSelection(currentPosition)
                listIptvChannels.smoothScrollToPosition(currentPosition)
            }
        }
        playStreamDirectly(filteredChannels[position])
    }

    private fun playStreamDirectly(ch: ProStreamEngine.StreamItem) {
        if (currentPlayingChannel != null && currentPlayingChannel?.url != ch.url) {
            prevPlayingChannel = currentPlayingChannel
        }
        currentPlayingChannel = ch
        liveResolutionText = ""
        val lastKey = if (isIptvActiveMode) "last_iptv_channel_url" else "last_tv_channel_url"
        getProfilePrefs().edit().putString(lastKey, ch.url).apply()

        txtNowPlaying.text = ch.name
        btnPlayPauseTv.text = "⏸"
        updateCurrentFavButton()
        channelAdapter?.notifyDataSetChanged()
        val prefix = if (isIptvActiveMode) "IPTV" else "Canlı TV"
        carMediaSession?.updatePlayback(true, ch.name, "$prefix • ${ch.group}")
        if (isFullscreen) showFullscreenHud()

        txtZappingChannel.text = "${prefix.uppercase(Locale("tr"))}\n${ch.name}\nHızlı bağlantı kuruluyor..."
        tvZappingOverlay.alpha = 0f; tvZappingOverlay.visibility = View.VISIBLE
        tvZappingOverlay.animate().alpha(1f).setDuration(140).start()

        triedFallbackUa = false
        typeSaved = false
        val remembered = getProfilePrefs().getString("st_${ch.url.hashCode()}", "") ?: ""
        val preferHls = remembered == "h" || (remembered.isEmpty() && ProStreamEngine.looksHls(ch.url))
        triedHls = preferHls
        startStreamAttempt(ch, forceHls = preferHls)
        mainHandler.postDelayed({ hideZappingOverlay() }, 3500)
    }

    private fun startStreamAttempt(ch: ProStreamEngine.StreamItem, forceHls: Boolean) {
        usingHls = forceHls
        val ua = when {
            triedFallbackUa -> ProStreamEngine.FALLBACK_UA
            ch.userAgent.isNotEmpty() -> ch.userAgent
            else -> ProStreamEngine.DEFAULT_UA
        }
        tvHttpFactory.setUserAgent(ua)
        val headers = HashMap<String, String>()
        if (ch.referer.isNotEmpty()) headers["Referer"] = ch.referer
        tvHttpFactory.setDefaultRequestProperties(headers)

        val player = ensureExoPlayer()
        ProStreamEngine.applyQuality(player, selectedMaxQuality, forceLowestForFastStart = true)
        mainHandler.removeCallbacks(restoreQualityRunnable)
        mainHandler.postDelayed(restoreQualityRunnable, 8000)

        player.setMediaSource(ProStreamEngine.buildMediaSource(context, tvHttpFactory, ch.url, forceHls))
        player.prepare()
        player.play()
    }

    private fun hideZappingOverlay() {
        if (tvZappingOverlay.visibility == View.VISIBLE) {
            tvZappingOverlay.animate().alpha(0f).setDuration(200).withEndAction {
                tvZappingOverlay.visibility = View.GONE
            }.start()
        }
    }

    private fun showCategoryPicker() {
        val cats = LinkedHashSet<String>()
        cats.add("Tüm kanallar")
        for (ch in allChannels) if (ch.group.isNotBlank()) cats.add(ch.group)
        val items = cats.toList()
        showInRootListPicker("📂 Kategori Seçin", items) { which ->
            selectedCategory = if (which == 0) "ALL" else items[which]
            btnCategoryFilter.text = if (selectedCategory == "ALL") "Tüm kanallar ▾" else "$selectedCategory ▾"
            filterChannels(editChannelSearch.text.toString(), preserveScroll = false)
        }
    }

    private fun parseFavoriteList(jsonStr: String?, target: MutableList<ProStreamEngine.StreamItem>) {
        target.clear()
        if (jsonStr == null) return
        try {
            val arr = JSONArray(jsonStr)
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                target.add(
                    ProStreamEngine.StreamItem(
                        name = o.getString("name"), url = o.getString("url"),
                        sourceName = "⭐ Favori", group = o.optString("group", "Favoriler"),
                        logo = o.optString("logo", ""), userAgent = o.optString("ua", ""), referer = o.optString("ref", "")
                    )
                )
            }
        } catch (_: Exception) {}
    }

    private fun serializeFavoriteList(source: List<ProStreamEngine.StreamItem>): String {
        val arr = JSONArray()
        for (ch in source) {
            val o = JSONObject()
            o.put("name", ch.name); o.put("url", ch.url); o.put("group", ch.group)
            o.put("logo", ch.logo); o.put("ua", ch.userAgent); o.put("ref", ch.referer)
            arr.put(o)
        }
        return arr.toString()
    }

    private fun loadFavorites() {
        val p = getProfilePrefs()
        parseFavoriteList(p.getString("favorite_channels_json", null), favoriteChannels)
        parseFavoriteList(p.getString("favorite_iptv_channels_json", null), favoriteIptvChannels)
    }

    private fun saveFavorites() {
        getProfilePrefs().edit()
            .putString("favorite_channels_json", serializeFavoriteList(favoriteChannels))
            .putString("favorite_iptv_channels_json", serializeFavoriteList(favoriteIptvChannels))
            .apply()
    }

    private fun isFavorite(url: String): Boolean = activeFavorites().any { it.url == url }

    private fun toggleFavorite(channel: ProStreamEngine.StreamItem) {
        val favList = activeFavorites()
        val idx = favList.indexOfFirst { it.url == channel.url }
        if (idx != -1) {
            favList.removeAt(idx)
            Toast.makeText(context, "${channel.name} favorilerden çıkarıldı.", Toast.LENGTH_SHORT).show()
        } else {
            favList.add(0, channel.copy(sourceName = "⭐ Favori"))
            Toast.makeText(context, "⭐ ${channel.name} favorilere eklendi!", Toast.LENGTH_SHORT).show()
        }
        saveFavorites(); updateCurrentFavButton()
        if (currentPlaylistIndex == -1) { allChannels.clear(); allChannels.addAll(favList) }
        buildPlaylistChips()
        filterChannels(editChannelSearch.text.toString(), preserveScroll = true)
    }

    private fun updateCurrentFavButton() {
        val ch = currentPlayingChannel
        if (ch != null && isFavorite(ch.url)) {
            btnFavCurrent.text = "★"; btnFavCurrent.setTextColor(0xFFF59E0B.toInt())
        } else {
            btnFavCurrent.text = "☆"; btnFavCurrent.setTextColor(currentPack().textSecondary)
        }
    }

    private fun addDefaultPlaylists() {
        playlists.add(
            PlaylistItem(
                "Pro Türk TV",
                DEFAULT_PRO_TURK_TV_M3U_URL,
                isDefault = true
            )
        )
    }

    private companion object {
        const val DEFAULT_PRO_TURK_TV_M3U_URL =
            "https://m3u.ch/pl/cad153c8a0017ddd0ed9d94626d4e839_ae67b8c979274afbf65045873f61a3ec.m3u"
    }

    private fun isXtreamLikePlaylist(item: PlaylistItem): Boolean {
        val u = item.url.lowercase(Locale.ROOT)
        return u.contains("/get.php?") && u.contains("username=") && u.contains("password=")
    }

    private fun loadPlaylists() {
        val prefs = getProfilePrefs()
        val jsonStr = prefs.getString("m3u_playlists_json", null)
        playlists.clear()
        if (jsonStr == null) {
            addDefaultPlaylists()
            prefs.edit().putBoolean("cleaned_noisy_defaults_v2", true).apply()
            savePlaylists()
        } else {
            try {
                val arr = JSONArray(jsonStr)
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val url = o.getString("url")
                    playlists.add(
                        PlaylistItem(
                            name = if (url == DEFAULT_PRO_TURK_TV_M3U_URL) "Pro Türk TV" else o.getString("name"),
                            url = url,
                            isDefault = url == DEFAULT_PRO_TURK_TV_M3U_URL
                        )
                    )
                }
            } catch (_: Exception) { addDefaultPlaylists() }

            if (!prefs.getBoolean("cleaned_noisy_defaults_v2", false)) {
                playlists.removeAll {
                    it.url.contains("onureroz.com/indirmeler/turk", ignoreCase = true) ||
                        it.url.contains("antensiztv.com.tr/turktv.m3u", ignoreCase = true)
                }
                if (playlists.isEmpty()) addDefaultPlaylists()
                prefs.edit().putBoolean("cleaned_noisy_defaults_v2", true).apply()
                savePlaylists()
            }
        }
    }

    private fun savePlaylists() {
        val arr = JSONArray()
        for (item in playlists.filterNot { it.isShared }) {
            val o = JSONObject(); o.put("name", item.name); o.put("url", item.url); arr.put(o)
        }
        getProfilePrefs().edit().putString("m3u_playlists_json", arr.toString()).apply()
    }

    private fun loadXtreamPlaylists() {
        val prefs = getProfilePrefs()
        val jsonStr = prefs.getString("xtream_playlists_json", null)
        xtreamPlaylists.clear()
        if (jsonStr != null) {
            try {
                val arr = JSONArray(jsonStr)
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    xtreamPlaylists.add(PlaylistItem(o.getString("name"), o.getString("url")))
                }
            } catch (_: Exception) {}
        }

        if (!prefs.getBoolean("migrated_xtream_split_v1", false)) {
            val moved = playlists.filter { isXtreamLikePlaylist(it) }
            if (moved.isNotEmpty()) {
                for (m in moved) {
                    if (xtreamPlaylists.none { it.url == m.url }) {
                        xtreamPlaylists.add(m)
                    }
                }
                playlists.removeAll { isXtreamLikePlaylist(it) }
                if (playlists.isEmpty()) addDefaultPlaylists()
                savePlaylists()
                saveXtreamPlaylists()
            }
            prefs.edit().putBoolean("migrated_xtream_split_v1", true).apply()
        }
    }

    private fun saveXtreamPlaylists() {
        val arr = JSONArray()
        for (item in xtreamPlaylists) {
            val o = JSONObject(); o.put("name", item.name); o.put("url", item.url); arr.put(o)
        }
        getProfilePrefs().edit().putString("xtream_playlists_json", arr.toString()).apply()
    }

    private fun formatXtreamSubtitle(url: String): String {
        return try {
            val uri = Uri.parse(url)
            val host = uri.host ?: url
            val port = if (uri.port > 0) ":${uri.port}" else ""
            val user = uri.getQueryParameter("username") ?: ""
            if (user.isNotEmpty()) "$host$port  •  Kullanıcı: $user" else "$host$port"
        } catch (_: Exception) {
            url
        }
    }

    private fun renderXtreamAccounts() {
        val pack = currentPack()
        xtreamAccountsContainer.removeAllViews()
        if (xtreamPlaylists.isEmpty()) {
            xtreamAccountsContainer.addView(TextView(context).apply {
                text = "Henüz kayıtlı Xtream IPTV hesabı yok. Yukarıdan sunucu, kullanıcı adı ve şifrenizi ekleyip IPTV Oynatıcı'dan izleyebilirsiniz."
                textSize = 12f
                setTextColor(pack.textSecondary)
                setPadding(6, 6, 6, 10)
            })
            return
        }

        val btnH = dp(36)
        for (i in xtreamPlaylists.indices) {
            val item = xtreamPlaylists[i]
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                setPadding(16, 12, 12, 12)
                background = ThemeEngine.roundedBox(context, pack.inputBg, pack.cardBorder, 10f)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(8) }
            }
            val tv = TextView(context).apply {
                text = "${item.name}\n${formatXtreamSubtitle(item.url)}"
                textSize = 12f; setTextColor(pack.textPrimary)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    rightMargin = dp(8)
                }
            }
            val playBtn = Button(context).apply {
                text = "▶ İzle"; textSize = 11f; isAllCaps = false; setTextColor(0xFFFFFFFF.toInt())
                background = ThemeEngine.accentButton3D(context, pack, 8f)
                setPadding(14, 0, 14, 0)
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, btnH).apply {
                    rightMargin = dp(6)
                }
                setOnClickListener {
                    pendingIptvAccountIndex = i
                    openAppById("iptv")
                }
            }
            val delBtn = Button(context).apply {
                text = "🗑 Sil"; textSize = 11f; isAllCaps = false; setTextColor(0xFFFFFFFF.toInt())
                background = ThemeEngine.roundedBox(context, 0xFFDC2626.toInt(), 0xFF991B1B.toInt(), 8f)
                setPadding(14, 0, 14, 0)
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, btnH)
                setOnClickListener {
                    showInRootConfirmDialog(
                        "Xtream Hesabını Sil",
                        "'${item.name}' hesabını silmek istediğinize emin misiniz?",
                        "Evet, Sil",
                        {
                            xtreamPlaylists.removeAt(i)
                            saveXtreamPlaylists()
                            renderXtreamAccounts()
                            Toast.makeText(context, "${item.name} silindi.", Toast.LENGTH_SHORT).show()
                        }
                    )
                }
            }
            row.addView(tv); row.addView(playBtn); row.addView(delBtn)
            xtreamAccountsContainer.addView(row)
        }
    }

    private fun renderSettingsPlaylists() {
        val pack = currentPack()
        settingsPlaylistsContainer.removeAllViews()
        for (item in playlists) {
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                setPadding(18, 12, 14, 12)
                background = ThemeEngine.roundedBox(context, pack.cardBg, pack.cardBorder, 10f)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = 10 }
            }
            val tv = TextView(context).apply {
                val sourceType = when {
                    item.isShared -> "☁ Ortak / Otomatik"
                    item.isDefault -> "Varsayılan / Kişisel"
                    else -> "Kişisel"
                }
                val displayName = if (item.isDefault) "Pro Türk TV" else item.name
                text = "$sourceType\n$displayName\n${item.url}"; textSize = 12f; setTextColor(pack.textPrimary)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            val delBtn = Button(context).apply {
                text = if (item.isShared || item.isDefault) "Gizle" else "🗑 Sil"
                textSize = 11f; isAllCaps = false; setTextColor(0xFFFFFFFF.toInt())
                background = ThemeEngine.roundedBox(context, 0xFFDC2626.toInt(), 0xFF991B1B.toInt(), 8f)
                setPadding(16, 0, 16, 0)
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, 76)
                setOnClickListener {
                    showInRootConfirmDialog(
                        if (item.isShared || item.isDefault) "Listeyi Gizle" else "Listeyi Sil",
                        if (item.isShared || item.isDefault) {
                            "'${item.name}' yalnızca bu cihazda gizlenecek. Varsayılan listeleri geri yükleyince tekrar görünür."
                        } else {
                            "'${item.name}' listesini silmek istediğinize emin misiniz?"
                        },
                        if (item.isShared || item.isDefault) "Bu Cihazda Gizle" else "Evet, Sil",
                        {
                            if (item.isShared) {
                                val id = item.sharedId
                                if (id != null) {
                                    val hidden = getProfilePrefs()
                                        .getStringSet("hidden_shared_live_ids", mutableSetOf())
                                        .orEmpty().toMutableSet()
                                    hidden.add(id)
                                    getProfilePrefs().edit().putStringSet("hidden_shared_live_ids", hidden).apply()
                                    applySharedMediaSources(sharedMediaSources.toList())
                                }
                            } else {
                                playlists.remove(item)
                                savePlaylists()
                                renderSettingsPlaylists()
                            }
                            buildPlaylistChips()
                            Toast.makeText(
                                context,
                                if (item.isShared || item.isDefault) "${item.name} bu cihazda gizlendi." else "${item.name} silindi.",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    )
                }
            }
            row.addView(tv); row.addView(delBtn)
            settingsPlaylistsContainer.addView(row)
        }
    }

    private fun buildPlaylistChips() {
        val pack = currentPack()
        val list = activePlaylists()
        val favList = activeFavorites()
        playlistChipsContainer.removeAllViews()
        fun addChip(label: String, isSelected: Boolean, onClick: () -> Unit) {
            val btn = Button(context).apply {
                text = label; textSize = 10f; isAllCaps = false; setPadding(14, 0, 14, 0)
                background = if (isSelected) ThemeEngine.accentButton3D(context, pack, 8f) else ThemeEngine.card3D(context, pack, 8f)
                setTextColor(if (isSelected) 0xFFFFFFFF.toInt() else pack.textPrimary)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.MATCH_PARENT
                ).apply { rightMargin = 6 }
                setOnClickListener { onClick() }
            }
            playlistChipsContainer.addView(btn)
        }
        if (list.size > 1) {
            val allLabel = if (isIptvActiveMode) "🌐 Tüm Hesaplar" else "🌐 Tüm Listeler"
            addChip(allLabel, currentPlaylistIndex == -2) {
                currentPlaylistIndex = -2; selectedCategory = "ALL"; btnCategoryFilter.text = "Tüm kanallar ▾"
                buildPlaylistChips(); fetchAllPlaylistsMerged()
            }
        }
        addChip("⭐ Favoriler (${favList.size})", currentPlaylistIndex == -1) {
            currentPlaylistIndex = -1; selectedCategory = "ALL"; btnCategoryFilter.text = "Tüm kanallar ▾"
            buildPlaylistChips()
            allChannels.clear(); allChannels.addAll(favList)
            filterChannels(editChannelSearch.text.toString(), preserveScroll = false)
        }
        for (i in list.indices) {
            addChip(list[i].name, i == currentPlaylistIndex) {
                currentPlaylistIndex = i; selectedCategory = "ALL"; btnCategoryFilter.text = "Tüm kanallar ▾"
                buildPlaylistChips(); fetchSinglePlaylist(i)
            }
        }
    }

    private fun autoStartRememberedOrFirst() {
        if (!tvAutoResumeLast || currentPlayingChannel != null || filteredChannels.isEmpty()) return
        val lastKey = if (isIptvActiveMode) "last_iptv_channel_url" else "last_tv_channel_url"
        val lastUrl = getProfilePrefs().getString(lastKey, "") ?: ""
        val idx = if (lastUrl.isNotEmpty()) filteredChannels.indexOfFirst { it.url == lastUrl } else -1
        playChannelAt(if (idx >= 0) idx else 0)
    }

    private fun fetchAllPlaylistsMerged() {
        val modeAtStart = isIptvActiveMode
        val snapshot = activePlaylists().toList()
        txtNowPlaying.text = "⏳ Kanallar hazırlanıyor..."
        Thread {
            val cachedMerged = mutableListOf<ProStreamEngine.StreamItem>()
            val cachedSeen = HashSet<String>()
            for (pl in snapshot) {
                val cText = ProStreamEngine.readCache(ProStreamEngine.cacheFile(context, pl.url))
                if (cText != null) {
                    for (ch in ProStreamEngine.parseM3u(cText, pl.name)) if (cachedSeen.add(ch.url)) cachedMerged.add(ch)
                }
            }
            if (cachedMerged.isNotEmpty()) {
                mainHandler.post {
                    if (isIptvActiveMode != modeAtStart || currentPlaylistIndex != -2) return@post
                    allChannels.clear(); allChannels.addAll(cachedMerged)
                    filterChannels(editChannelSearch.text.toString(), preserveScroll = false)
                    autoStartRememberedOrFirst()
                }
            }

            val freshMerged = mutableListOf<ProStreamEngine.StreamItem>()
            val freshSeen = HashSet<String>()
            for (pl in snapshot) {
                try {
                    val text = ProStreamEngine.downloadText(pl.url)
                    ProStreamEngine.writeCache(ProStreamEngine.cacheFile(context, pl.url), text)
                    for (ch in ProStreamEngine.parseM3u(text, pl.name)) if (freshSeen.add(ch.url)) freshMerged.add(ch)
                } catch (_: Exception) {
                    val fallback = ProStreamEngine.readCache(ProStreamEngine.cacheFile(context, pl.url))
                    if (fallback != null) {
                        for (ch in ProStreamEngine.parseM3u(fallback, pl.name)) if (freshSeen.add(ch.url)) freshMerged.add(ch)
                    }
                }
            }
            mainHandler.post {
                if (isIptvActiveMode != modeAtStart || currentPlaylistIndex != -2) return@post
                if (freshMerged.isNotEmpty()) {
                    allChannels.clear(); allChannels.addAll(freshMerged)
                    filterChannels(editChannelSearch.text.toString(), preserveScroll = true)
                    autoStartRememberedOrFirst()
                } else if (allChannels.isEmpty()) {
                    txtNowPlaying.text = "⚠ Kanal bulunamadı"
                }
            }
        }.start()
    }

    private fun fetchSinglePlaylist(index: Int) {
        val modeAtStart = isIptvActiveMode
        val list = activePlaylists()
        if (index !in list.indices) return
        val pl = list[index]
        if (ProStreamEngine.isDirectStream(pl.url)) {
            val single = listOf(ProStreamEngine.StreamItem(pl.name, pl.url, pl.name, "Doğrudan Yayın"))
            allChannels.clear(); allChannels.addAll(single)
            filterChannels(editChannelSearch.text.toString(), preserveScroll = false)
            if (currentPlayingChannel?.url != single[0].url || (exoPlayer?.mediaItemCount ?: 0) == 0) {
                playChannelAt(0)
            }
            return
        }
        txtNowPlaying.text = "⏳ ${pl.name} yükleniyor..."
        Thread {
            val cf = ProStreamEngine.cacheFile(context, pl.url)
            val cached = ProStreamEngine.readCache(cf)
            if (cached != null) {
                val parsed = ProStreamEngine.parseM3u(cached, pl.name)
                if (parsed.isNotEmpty()) {
                    mainHandler.post {
                        if (isIptvActiveMode != modeAtStart || currentPlaylistIndex != index) return@post
                        allChannels.clear(); allChannels.addAll(parsed)
                        filterChannels(editChannelSearch.text.toString(), preserveScroll = false)
                        autoStartRememberedOrFirst()
                    }
                }
            }
            try {
                val freshText = ProStreamEngine.downloadText(pl.url)
                if (ProStreamEngine.isHlsManifestText(freshText)) {
                    val one = listOf(ProStreamEngine.StreamItem(pl.name, pl.url, pl.name, "Canlı Yayın"))
                    mainHandler.post {
                        if (isIptvActiveMode != modeAtStart || currentPlaylistIndex != index) return@post
                        allChannels.clear(); allChannels.addAll(one)
                        filterChannels(editChannelSearch.text.toString(), preserveScroll = false)
                        if (currentPlayingChannel?.url != one[0].url || (exoPlayer?.mediaItemCount ?: 0) == 0) {
                            playChannelAt(0)
                        }
                    }
                    return@Thread
                }
                val freshList = ProStreamEngine.parseM3u(freshText, pl.name)
                if (freshList.isNotEmpty()) {
                    ProStreamEngine.writeCache(cf, freshText)
                    mainHandler.post {
                        if (isIptvActiveMode != modeAtStart || currentPlaylistIndex != index) return@post
                        allChannels.clear(); allChannels.addAll(freshList)
                        filterChannels(editChannelSearch.text.toString(), preserveScroll = true)
                        autoStartRememberedOrFirst()
                    }
                } else if (cached == null) {
                    mainHandler.post {
                        if (isIptvActiveMode == modeAtStart && currentPlaylistIndex == index) {
                            txtNowPlaying.text = "⚠ Hesapta kanal bulunamadı (bilgileri kontrol edin)"
                        }
                    }
                }
            } catch (_: Exception) {
                if (cached == null) {
                    mainHandler.post {
                        if (isIptvActiveMode == modeAtStart && currentPlaylistIndex == index) {
                            txtNowPlaying.text = "⚠ Liste yüklenemedi (sunucu / şifre kontrol edin)"
                        }
                    }
                }
            }
        }.start()
    }

    private fun filterChannels(query: String, preserveScroll: Boolean) {
        val firstVisible = if (preserveScroll) listIptvChannels.firstVisiblePosition else 0
        val topOffset = if (preserveScroll) (listIptvChannels.getChildAt(0)?.top ?: 0) else 0

        val q = query.trim().lowercase(Locale("tr"))
        val matched = allChannels.filter { ch ->
            val catOk = selectedCategory == "ALL" || ch.group.equals(selectedCategory, ignoreCase = true)
            val qOk = q.isEmpty() || ch.name.lowercase(Locale("tr")).contains(q)
            catOk && qOk
        }
        val sorted = matched.sortedWith(compareByDescending<ProStreamEngine.StreamItem> { isFavorite(it.url) })

        filteredChannels.clear()
        filteredChannels.addAll(sorted)
        currentChannelIndex = filteredChannels.indexOfFirst { it.url == currentPlayingChannel?.url }

        val badgeColors = intArrayOf(0xFF0284C7.toInt(), 0xFFDC2626.toInt(), 0xFF059669.toInt(), 0xFFD97706.toInt(), 0xFF7C3AED.toInt())
        if (channelAdapter == null) {
            channelAdapter = object : ArrayAdapter<ProStreamEngine.StreamItem>(context, R.layout.item_channel_row, filteredChannels) {
                override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                    val view = convertView ?: LayoutInflater.from(context).inflate(R.layout.item_channel_row, parent, false)
                    val pack = currentPack()
                    val item = filteredChannels[position]
                    val rowRoot = view.findViewById(R.id.channelRowRoot) as LinearLayout
                    val txtBadge = view.findViewById(R.id.txtChBadge) as TextView
                    val imgLogo = view.findViewById(R.id.imgChLogo) as ImageView
                    val txtName = view.findViewById(R.id.txtChName) as TextView
                    val txtSub = view.findViewById(R.id.txtChSub) as TextView
                    val btnStar = view.findViewById(R.id.btnFavStar) as TextView

                    val isPlaying = currentPlayingChannel?.url == item.url
                    if (isPlaying) {
                        rowRoot.background = ThemeEngine.accentButton3D(context, pack, 10f)
                        txtName.setTextColor(0xFFFFFFFF.toInt()); txtSub.setTextColor(0xFFE2E8F0.toInt())
                    } else {
                        rowRoot.background = ThemeEngine.roundedBox(context, pack.inputBg, pack.cardBorder, 10f)
                        txtName.setTextColor(pack.textPrimary); txtSub.setTextColor(pack.textSecondary)
                    }

                    val bCol = badgeColors[position % badgeColors.size]
                    txtBadge.background = ThemeEngine.roundedBox(context, bCol, bCol, 8f)
                    txtBadge.text = "${position + 1}"

                    if (item.logo.isNotEmpty()) {
                        imgLogo.visibility = View.VISIBLE; txtBadge.visibility = View.GONE
                        imgLogo.background = ThemeEngine.roundedBox(context, pack.inputBg, pack.cardBorder, 8f)
                        Glide.with(imgLogo).clear(imgLogo)
                        imgLogo.setImageDrawable(null)
                        try {
                            Glide.with(imgLogo)
                                .load(item.logo)
                                .override(128, 128)
                                .dontAnimate()
                                .diskCacheStrategy(DiskCacheStrategy.AUTOMATIC)
                                .into(imgLogo)
                        }
                        catch (_: Throwable) { imgLogo.visibility = View.GONE; txtBadge.visibility = View.VISIBLE }
                    } else {
                        imgLogo.visibility = View.GONE; txtBadge.visibility = View.VISIBLE
                    }

                    val fav = isFavorite(item.url)
                    val favPrefix = if (fav) "★ " else ""
                    txtName.text = "${position + 1}  $favPrefix${item.name}"
                    txtSub.text = item.group

                    btnStar.text = if (fav) "★" else "☆"
                    btnStar.setTextColor(if (fav) 0xFFF59E0B.toInt() else if (isPlaying) 0xFFFFFFFF.toInt() else pack.textSecondary)
                    btnStar.setOnClickListener { toggleFavorite(item) }
                    return view
                }
            }
            listIptvChannels.adapter = channelAdapter
        } else {
            channelAdapter?.notifyDataSetChanged()
        }

        if (preserveScroll && filteredChannels.isNotEmpty()) {
            listIptvChannels.setSelectionFromTop(firstVisible.coerceAtMost(filteredChannels.lastIndex), topOffset)
        }
    }

    // =========================================================
    // GALERİ, TAM EKRAN DOSTU WEB & SOL MENÜLÜ AYARLAR
    // =========================================================
    private fun showGalleryPanel() {
        stopAllBackgroundMedia()
        setWorkspaceSidebarVisible(false)
        btnToggleSidebar.visibility = View.VISIBLE
        isGalleryFullscreen = false
        galleryToolbar.visibility = View.VISIBLE
        galleryFullscreenControls.visibility = View.GONE
        listGalleryItems.visibility = View.VISIBLE
        panelGallery.post { applyGalleryResponsiveLayout() }
        animateSmoothEntry(panelGallery)
        requestGalleryData()
    }

    private fun requestGalleryData() {
        val phoneActivity = context as? PhoneMainActivity
        val permissions = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            arrayOf(
                Manifest.permission.READ_MEDIA_VIDEO,
                Manifest.permission.READ_MEDIA_AUDIO,
                Manifest.permission.READ_MEDIA_IMAGES
            )
        } else {
            arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
        val missingPermission = permissions.any {
            ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missingPermission && phoneActivity != null) {
                txtGalleryCount.text = "Galeri izni bekleniyor…"
                phoneActivity.requestMediaPermissions()
                return
        }
        if (missingPermission && !isPhoneDevice) {
            txtGalleryCount.text = "Galeri iznini önce telefondaki uygulamadan verin."
            Toast.makeText(
                context,
                "Galeri medyalarına erişmek için gerekli izni telefondaki uygulamadan verin.",
                Toast.LENGTH_LONG
            ).show()
            return
        }
        reloadGallery()
    }

    private fun applyGalleryResponsiveLayout() {
        val widthDp = if (panelGallery.width > 0) {
            (panelGallery.width / context.resources.displayMetrics.density).toInt()
        } else {
            context.resources.configuration.screenWidthDp
        }
        val compact = widthDp < 600
        galleryContentRow.orientation = if (compact) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
        listGalleryItems.layoutParams = if (compact) {
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(160)
            ).apply { bottomMargin = dp(6) }
        } else {
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 0.32f).apply {
                rightMargin = dp(8)
            }
        }
        galleryPreviewFrame.layoutParams = if (compact) {
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        } else {
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 0.68f)
        }
    }

    private fun setGalleryFullscreen(fullscreen: Boolean) {
        isGalleryFullscreen = fullscreen
        carKeyboard.hide()
        galleryToolbar.visibility = if (fullscreen) View.GONE else View.VISIBLE
        listGalleryItems.visibility = if (fullscreen) View.GONE else View.VISIBLE
        btnGalleryEnterFullscreen.visibility = if (fullscreen) View.GONE else View.VISIBLE
        galleryFullscreenControls.visibility = if (fullscreen) View.VISIBLE else View.GONE
        if (fullscreen) {
            workspaceTopBar.visibility = View.GONE
            topBarDivider.visibility = View.GONE
            setWorkspaceSidebarVisible(false)
            btnToggleSidebar.visibility = View.GONE
            mainHandler.removeCallbacks(hideGalleryFullscreenControlsRunnable)
            galleryFullscreenControls.visibility = View.VISIBLE
            mainHandler.postDelayed(hideGalleryFullscreenControlsRunnable, 4_000L)
            panelGallery.setPadding(0, 0, 0, 0)
            galleryContentRow.orientation = LinearLayout.VERTICAL
            galleryContentRow.layoutParams = (galleryContentRow.layoutParams as LinearLayout.LayoutParams).apply {
                height = 0
                weight = 1f
            }
            galleryPreviewFrame.layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.MATCH_PARENT
            )
        } else {
            mainHandler.removeCallbacks(hideGalleryFullscreenControlsRunnable)
            panelGallery.setPadding(dp(8), dp(8), dp(8), dp(8))
            workspaceTopBar.visibility = View.VISIBLE
            topBarDivider.visibility = View.VISIBLE
            setWorkspaceSidebarVisible(false)
            btnToggleSidebar.visibility = View.VISIBLE
            galleryContentRow.layoutParams = (galleryContentRow.layoutParams as LinearLayout.LayoutParams).apply {
                height = 0
                weight = 1f
            }
            applyGalleryResponsiveLayout()
        }
        currentGalleryItem?.let(::applyGalleryResizeMode)
    }

    private fun toggleGalleryFullscreenControls() {
        if (!isGalleryFullscreen) return
        if (galleryFullscreenControls.visibility == View.VISIBLE) {
            mainHandler.removeCallbacks(hideGalleryFullscreenControlsRunnable)
            galleryFullscreenControls.visibility = View.GONE
        } else {
            galleryFullscreenControls.visibility = View.VISIBLE
            mainHandler.removeCallbacks(hideGalleryFullscreenControlsRunnable)
            mainHandler.postDelayed(hideGalleryFullscreenControlsRunnable, 4_000L)
        }
    }

    private fun cycleGalleryResizeMode() {
        galleryResizeMode = (galleryResizeMode + 1) % 3
        currentGalleryItem?.let(::applyGalleryResizeMode)
    }

    private fun applyGalleryResizeMode(item: MediaFileItem) {
        val label = when (galleryResizeMode) {
            1 -> if (item.type == "image") "Kırp" else "Yakınlaştır"
            2 -> if (item.type == "image") "İçeride" else "Doldur"
            else -> "Sığdır"
        }
        btnGalleryResize.text = label
        if (item.type == "image") {
            galleryImageView.scaleType = when (galleryResizeMode) {
                1 -> ImageView.ScaleType.CENTER_CROP
                2 -> ImageView.ScaleType.CENTER_INSIDE
                else -> ImageView.ScaleType.FIT_CENTER
            }
        } else {
            galleryPlayerView.resizeMode = when (galleryResizeMode) {
                1 -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                2 -> AspectRatioFrameLayout.RESIZE_MODE_FILL
                else -> AspectRatioFrameLayout.RESIZE_MODE_FIT
            }
        }
    }

    fun reloadGallery() {
        val type = currentGalleryType
        val generation = ++galleryLoadGeneration
        allGalleryFiles.clear()
        galleryFiles.clear()
        txtGalleryCount.text = "Yükleniyor…"
        listGalleryItems.adapter = ArrayAdapter(
            context,
            android.R.layout.simple_list_item_1,
            listOf("Medya dosyaları yükleniyor…")
        )
        Thread {
            val loaded = mutableListOf<MediaFileItem>()
            var failure: Exception? = null
            val uri = when (type) {
                "audio" -> MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
                "image" -> MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                else -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            }
            val projection = arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME)
            try {
                context.contentResolver.query(
                    uri,
                    projection,
                    null,
                    null,
                    "${MediaStore.MediaColumns.DATE_ADDED} DESC"
                )?.use { cursor ->
                    val idCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                    val nameCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
                    while (cursor.moveToNext()) {
                        loaded.add(
                            MediaFileItem(
                                cursor.getString(nameCol) ?: "Medya",
                                ContentUris.withAppendedId(uri, cursor.getLong(idCol)),
                                type
                            )
                        )
                    }
                }
            } catch (e: Exception) {
                failure = e
            }
            mainHandler.post {
                if (generation != galleryLoadGeneration || type != currentGalleryType || isReleased) return@post
                failure?.let { error ->
                    txtGalleryCount.text = "Okunamadı"
                    Toast.makeText(context, "Galeri okunamadı: ${error.localizedMessage}", Toast.LENGTH_LONG).show()
                }
                allGalleryFiles.clear()
                allGalleryFiles.addAll(loaded)
                filterGallery(editGallerySearch.text.toString())
            }
        }.start()

        val pack = currentPack()
        for ((b, t) in listOf(btnGalVideos to "video", btnGalAudio to "audio", btnGalImages to "image")) {
            if (t == currentGalleryType) {
                b.background = ThemeEngine.accentButton3D(context, pack, 10f); b.setTextColor(0xFFFFFFFF.toInt())
            } else styleCardBtn(b, pack)
        }
        styleInput(editGallerySearch, pack)
        styleCardBtn(btnGallerySearchKeyboard, pack)
        styleCardBtn(btnGalleryClearSearch, pack)
        styleCardBtn(btnGalleryEnterFullscreen, pack)
        styleCardBtn(btnGalleryResize, pack)
        styleCardBtn(btnGalleryExitFullscreen, pack)
        txtGalleryCount.setTextColor(pack.textSecondary)
    }

    private fun filterGallery(query: String) {
        val cleanQuery = query.trim().lowercase(Locale.getDefault())
        galleryFiles.clear()
        galleryFiles.addAll(
            if (cleanQuery.isEmpty()) allGalleryFiles
            else allGalleryFiles.filter { it.title.lowercase(Locale.getDefault()).contains(cleanQuery) }
        )
        txtGalleryCount.text = if (cleanQuery.isEmpty()) {
            "${galleryFiles.size} öğe"
        } else {
            "${galleryFiles.size} sonuç / ${allGalleryFiles.size}"
        }
        val labels = if (galleryFiles.isEmpty()) {
            listOf(if (allGalleryFiles.isEmpty()) "Medya bulunamadı veya erişim izni yok" else "Aramayla eşleşen dosya yok")
        } else galleryFiles.map { it.title }
        listGalleryItems.adapter = object : ArrayAdapter<String>(context, android.R.layout.simple_list_item_1, labels) {
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val v = super.getView(position, convertView, parent) as TextView
                val pack = currentPack()
                v.setTextColor(pack.textPrimary)
                v.background = ThemeEngine.roundedBox(context, pack.cardBg, pack.cardBorder, 8f)
                return v
            }
        }
    }
private fun playGalleryStep(step: Int) {
    if (galleryFiles.isEmpty()) return
    val currentIndex = galleryFiles.indexOfFirst { it.uri == currentGalleryItem?.uri }
    val nextIndex = if (currentIndex < 0) 0 else (currentIndex + step + galleryFiles.size) % galleryFiles.size
    playGalleryItem(galleryFiles[nextIndex])
    listGalleryItems.setSelection(nextIndex)
}
    private fun playGalleryItem(item: MediaFileItem) {
        currentGalleryItem = item
        applyGalleryResizeMode(item)
        if (item.type == "image") {
            galleryPlayer?.stop(); galleryPlayerView.visibility = View.GONE
            carMediaSession?.setInactive()
            galleryImageView.visibility = View.VISIBLE
            Glide.with(galleryImageView).load(item.uri).into(galleryImageView)
        } else {
            galleryImageView.visibility = View.GONE; galleryPlayerView.visibility = View.VISIBLE
            if (galleryPlayer == null) {
                galleryPlayer = ExoPlayer.Builder(context).build()
                galleryPlayerView.player = galleryPlayer
                galleryPlayer?.addListener(object : Player.Listener {
                    override fun onIsPlayingChanged(isPlaying: Boolean) {
                        currentGalleryItem?.let {
                            carMediaSession?.updatePlayback(isPlaying, it.title, "Galeri")
                        }
                    }

                    private fun playGalleryStep(step: Int) {
                        if (galleryFiles.isEmpty()) return
                        val currentIndex = galleryFiles.indexOfFirst { it.uri == currentGalleryItem?.uri }
                        val nextIndex = if (currentIndex < 0) {
                            if (step > 0) 0 else galleryFiles.lastIndex
                        } else {
                            (currentIndex + step + galleryFiles.size) % galleryFiles.size
                        }
                        playGalleryItem(galleryFiles[nextIndex])
                    }
                })
            }
            galleryPlayer?.setMediaItem(MediaItem.fromUri(item.uri))
            galleryPlayer?.prepare(); galleryPlayer?.play()
            galleryPlayerView.showController()
            carMediaSession?.updatePlayback(true, item.title, "Galeri")
        }
        if (isGalleryFullscreen) {
            galleryFullscreenControls.visibility = View.VISIBLE
            mainHandler.removeCallbacks(hideGalleryFullscreenControlsRunnable)
            mainHandler.postDelayed(hideGalleryFullscreenControlsRunnable, 4_000L)
        }
    }

    private fun openWeb(
        url: String,
        showBar: Boolean,
        appKey: String,
        appId: String = appKey,
        supportsCredentials: Boolean = appKey.isNotEmpty()
    ) {
        webView.settings.userAgentString = if (appId == "chrome") {
            mobileStreamingUserAgent
                .replace(Regex("\\(Linux; Android [^)]*\\)"), "(X11; Linux x86_64)")
                .replace(" Mobile ", " ")
        } else {
            mobileStreamingUserAgent
        }
        stopAllBackgroundMedia(nextWebUrl = url)
        activeWebAppKey = appKey
        activeWebAppId = appId
        activeWebSupportsCredentials = supportsCredentials
        webShowAddressBar = showBar
        isWebImmersive = false
        setWorkspaceSidebarVisible(false)
        btnToggleSidebar.visibility = View.GONE
        btnToggleWebVol.visibility = View.VISIBLE
        btnToggleWebFull.visibility = View.GONE
        btnWebCredentials.visibility = if (supportsCredentials) View.VISIBLE else View.GONE
        styleWebControls()
        browserBar.visibility = if (showBar) View.VISIBLE else View.GONE
        webBottomMediaBar.visibility = View.GONE
        workspaceTopBar.visibility = if (showBar) View.VISIBLE else View.GONE
        topBarDivider.visibility = if (showBar) View.VISIBLE else View.GONE
        animateSmoothEntry(panelWeb)
        webView.visibility = View.INVISIBLE
        webView.onResume()
        attachWebControls(webContentContainer)
        showWebControls()
        mainHandler.removeCallbacks(webRevealFallback)
        mainHandler.postDelayed(webRevealFallback, 1_500L)
    }

    private fun refreshRemoteConfig() {
        val previousKokpitUrl = licenseManager.getKokpitUrl()
        licenseManager.syncRemoteAppName { _ ->
            mainHandler.post {
                refreshAppNameUi()
                updateLicenseIndicators()
                val latestKokpitUrl = licenseManager.getKokpitUrl()
                if (latestKokpitUrl != previousKokpitUrl && currentAppId == "kokpit") {
                    openWeb(
                        latestKokpitUrl,
                        showBar = false,
                        appKey = "",
                        appId = "kokpit",
                        supportsCredentials = false
                    )
                }
            }
        }
    }

    private fun showSettingsPanel(initialTab: Int) {
        stopAllBackgroundMedia()
        setWorkspaceSidebarVisible(false)
        animateSmoothEntry(panelSettings)
        panelSettings.post { applyResponsiveSettingsLayout() }
        refreshVersionUi()
        refreshPlayerPrefsUi()
        refreshSystemHealthUi()
        editFilmM3uUrl.setText(getProfilePrefs().getString("film_m3u_url", RadioCatalog.DEFAULT_FILM_M3U_URL))
        editKokpitUrl.setText(licenseManager.getKokpitUrl())
        val mail = licenseManager.getLoggedInEmail() ?: ""
        txtAccountEmail.text = "👤 $mail"
        if (editLicenseEmail.text.isNullOrBlank()) editLicenseEmail.setText(mail)
        checkLicenseRememberMe.isChecked = licenseManager.isRememberLoginEnabled()
        val isAdmin = licenseManager.isAdmin(mail)
        adminPanelBox.visibility = if (isAdmin) View.VISIBLE else View.GONE
        adminKokpitConfigBox.visibility = if (isAdmin) View.VISIBLE else View.GONE
        if (isAdmin) {
            editGlobalAppName.setText(licenseManager.getAppName())
            editRemoteSyncUrl.setText(licenseManager.getRemoteConfigUrl())
            renderAdminKeys()
        }
        renderSettingsPlaylists()
        renderXtreamAccounts()
        renderAppVisibilityControls()
        showSettingsTab(initialTab)
        updateLicenseIndicators()
    }

    private fun showSettingsTab(index: Int) {
        currentSettingsTab = index
        val pack = currentPack()
        secM3u.visibility = if (index == 0) View.VISIBLE else View.GONE
        secXtream.visibility = if (index == 1) View.VISIBLE else View.GONE
        secPlayerSystem.visibility = if (index == 2) View.VISIBLE else View.GONE
        secThemes.visibility = if (index == 3) View.VISIBLE else View.GONE
        secLicense.visibility = if (index == 4) View.VISIBLE else View.GONE
        secGeneral.visibility = if (index == 5) View.VISIBLE else View.GONE
        secHomeScreen.visibility = if (index == 6) View.VISIBLE else View.GONE

        if (index == 0) {
            renderSettingsPlaylists()
        } else if (index == 1) {
            renderXtreamAccounts()
        } else if (index == 2) {
            refreshPlayerPrefsUi()
            refreshSystemHealthUi()
        } else if (index == 4) {
            updateLicenseIndicators()
        }

        val tabs = listOf(tabM3u, tabXtream, tabPlayer, tabThemes, tabLicense, tabGeneral, tabHomeScreen)
        for (i in tabs.indices) {
            if (i == index) {
                tabs[i].background = ThemeEngine.accentButton3D(context, pack, 10f)
                tabs[i].setTextColor(0xFFFFFFFF.toInt())
            } else styleCardBtn(tabs[i], pack)
        }
    }

    private fun styleAdminPlanButtons() {
        val pack = currentPack()
        for ((b, code) in listOf(btnPlanUnl to "UNL1", btnPlanYr to "YR01", btnPlanMo to "MO01")) {
            if (code == selectedAdminPlan) {
                b.background = ThemeEngine.accentButton3D(context, pack, 8f); b.setTextColor(0xFFFFFFFF.toInt())
            } else styleCardBtn(b, pack)
        }
    }

    private fun renderAdminKeys() {
        if (!licenseManager.isAdmin(licenseManager.getLoggedInEmail())) {
            adminPanelBox.visibility = View.GONE
            return
        }
        val pack = currentPack()
        val allList = licenseManager.getAdminGeneratedLicenses()

        var activeCnt = 0; var unusedCnt = 0; var expiredCnt = 0; var revokedCnt = 0; var deletedCnt = 0
        for (it in allList) {
            when (licenseManager.getEffectiveStatus(it)) {
                "ACTIVE" -> activeCnt++
                "UNUSED" -> unusedCnt++
                "EXPIRED" -> expiredCnt++
                "REVOKED" -> revokedCnt++
                "DELETED" -> deletedCnt++
            }
        }
        txtStatTotal.text = allList.size.toString()
        txtStatActive.text = activeCnt.toString()
        txtStatUnused.text = unusedCnt.toString()
        txtStatExpired.text = expiredCnt.toString()
        txtStatRevoked.text = revokedCnt.toString()
        txtStatDeleted.text = deletedCnt.toString()

        for ((b, sz) in listOf(btnPageSize20 to 20, btnPageSize30 to 30, btnPageSize50 to 50, btnPageSize100 to 100)) {
            if (sz == adminPageSize) { b.background = ThemeEngine.accentButton3D(context, pack, 8f); b.setTextColor(0xFFFFFFFF.toInt()) }
            else styleCardBtn(b, pack)
        }
        for ((b, st) in listOf(
            btnFilterAll to "ALL", btnFilterActive to "ACTIVE",
            btnFilterUnused to "UNUSED", btnFilterExpired to "EXPIRED",
            btnFilterRevoked to "REVOKED", btnFilterDeleted to "DELETED"
        )) {
            if (st == adminFilterStatus) { b.background = ThemeEngine.accentButton3D(context, pack, 8f); b.setTextColor(0xFFFFFFFF.toInt()) }
            else styleCardBtn(b, pack)
        }

        val q = adminSearchQuery.lowercase(Locale.getDefault())
        val filtered = allList.filter { item ->
            val eff = licenseManager.getEffectiveStatus(item)
            (adminFilterStatus == "ALL" || eff == adminFilterStatus) && (
                q.isEmpty() ||
                    item.targetEmail.lowercase(Locale.getDefault()).contains(q) ||
                    item.note.lowercase(Locale.getDefault()).contains(q) ||
                    item.key.lowercase(Locale.getDefault()).contains(q)
            )
        }

        txtAdminListTitle.text = "Üretilen Lisans Anahtarları (${filtered.size})"
        val totalPages = ((filtered.size + adminPageSize - 1) / adminPageSize).coerceAtLeast(1)
        if (adminCurrentPage > totalPages) adminCurrentPage = totalPages
        if (adminCurrentPage < 1) adminCurrentPage = 1

        val startIdx = (adminCurrentPage - 1) * adminPageSize
        val endIdx = minOf(startIdx + adminPageSize, filtered.size)
        val pageItems = if (filtered.isEmpty()) emptyList() else filtered.subList(startIdx, endIdx)

        txtAdminRangeInfo.text = if (filtered.isEmpty()) "Gösterilen: 0 / 0" else "Gösterilen: ${startIdx + 1}-$endIdx / ${filtered.size}"
        txtAdminPageInfo.text = "Sayfa $adminCurrentPage / $totalPages"
        btnAdminPrevPage.isEnabled = adminCurrentPage > 1
        btnAdminNextPage.isEnabled = adminCurrentPage < totalPages
        btnAdminPrevPage.alpha = if (btnAdminPrevPage.isEnabled) 1f else 0.45f
        btnAdminNextPage.alpha = if (btnAdminNextPage.isEnabled) 1f else 0.45f

        adminKeysContainer.removeAllViews()
        if (pageItems.isEmpty()) {
            adminKeysContainer.addView(TextView(context).apply {
                text = "Bu kritere uygun lisans anahtarı bulunamadı."
                textSize = 12f; setTextColor(pack.textSecondary); setPadding(10, 14, 10, 14)
            })
            return
        }

        val density = context.resources.displayMetrics.density
        val btnH = (34 * density).toInt()

        for ((offset, item) in pageItems.withIndex()) {
            val rowNo = startIdx + offset + 1
            val eff = licenseManager.getEffectiveStatus(item)
            val (statusLabel, statusColor) = when (eff) {
                "ACTIVE" -> "Aktif" to 0xFF10B981.toInt()
                "EXPIRED" -> "Süresi Dolmuş" to 0xFFF59E0B.toInt()
                "REVOKED" -> "İptal" to 0xFFEF4444.toInt()
                "DELETED" -> "Silinen" to 0xFFA855F7.toInt()
                else -> "Boşta" to 0xFF38BDF8.toInt()
            }
            val planText = when (item.planCode) { "UNL1" -> "SINIRSIZ"; "YR01" -> "SENELİK"; else -> "AYLIK" }

            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                setPadding(14, 10, 12, 10)
                background = ThemeEngine.roundedBox(context, pack.inputBg, pack.cardBorder, 10f)
                alpha = if (eff == "DELETED") 0.78f else 1f
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = (7 * density).toInt() }
            }

            val infoBox = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            infoBox.addView(TextView(context).apply {
                text = "#$rowNo  ${item.key}  •  $planText  •  $statusLabel"
                textSize = 11f; setTypeface(null, android.graphics.Typeface.BOLD); setTextColor(statusColor)
            })
            infoBox.addView(TextView(context).apply {
                val notePart = if (item.note.isNotEmpty()) " • ${item.note}" else ""
                text = "${item.targetEmail}$notePart"; textSize = 11f; setTextColor(pack.textPrimary)
            })
            infoBox.addView(TextView(context).apply {
                val extra = if (eff == "DELETED" && item.deletedAt > 0L) "  |  Silindi: ${licenseManager.formatDate(item.deletedAt)}" else ""
                text = "Üretim: ${licenseManager.formatDate(item.createdAt)}  |  Bitiş: ${licenseManager.formatExpiry(item)}$extra"
                textSize = 10f; setTextColor(pack.textSecondary)
            })

            val copyBtn = Button(context).apply {
                text = "📋 Kopyala"; textSize = 10f; isAllCaps = false
                background = ThemeEngine.accentButton3D(context, pack, 8f); setTextColor(0xFFFFFFFF.toInt())
                setPadding(12, 0, 12, 0)
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, btnH).apply { rightMargin = 5 }
                setOnClickListener {
                    copyToClipboard(item.key)
                    Toast.makeText(context, "Kopyalandı: ${item.key}", Toast.LENGTH_SHORT).show()
                }
            }
            val revokeBtn = Button(context).apply {
                text = "⊘ İptal"; textSize = 10f; isAllCaps = false
                background = ThemeEngine.card3D(context, pack, 8f); setTextColor(0xFFF59E0B.toInt())
                setPadding(10, 0, 10, 0)
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, btnH).apply { rightMargin = 5 }
                visibility = if (eff == "REVOKED" || eff == "DELETED") View.GONE else View.VISIBLE
                setOnClickListener {
                    showInRootConfirmDialog(
                        "Lisansı İptal Et",
                        "${item.targetEmail} için üretilen ${item.key} anahtarını iptal etmek istiyor musunuz?",
                        "Evet, İptal Et",
                        {
                            this@apply.isEnabled = false
                            licenseManager.revokeLicenseAsync(item.key) { success, message ->
                                mainHandler.post {
                                    this@apply.isEnabled = true
                                    Toast.makeText(
                                        context,
                                        message.ifBlank {
                                            if (success) "Lisans iptal edildi ve kara listeye alındı."
                                            else "Lisans iptal edilemedi."
                                        },
                                        Toast.LENGTH_SHORT
                                    ).show()
                                    if (success) renderAdminKeys()
                                }
                            }
                        },
                        negativeLabel = "Vazgeç"
                    )
                }
            }
            val delBtn = Button(context).apply {
                text = "🗑"; textSize = 12f
                background = ThemeEngine.roundedBox(context, 0xFFDC2626.toInt(), 0xFF991B1B.toInt(), 8f)
                setTextColor(0xFFFFFFFF.toInt()); setPadding(0, 0, 0, 0)
                layoutParams = LinearLayout.LayoutParams(btnH, btnH)
                visibility = if (eff == "DELETED") View.GONE else View.VISIBLE
                setOnClickListener {
                    showInRootConfirmDialog(
                        "Lisansı Sil ve Engelle",
                        "#$rowNo (${item.targetEmail} - ${item.key}) lisansını silmek istiyor musunuz?\n\nKayıt 'Silinen' listesine taşınır, kullanıcının erişimi anında kesilir ve bu anahtar bir daha kullanılamaz.",
                        "Evet, Sil",
                        {
                            this@apply.isEnabled = false
                            licenseManager.deleteLicenseAsync(item.key) { success, message ->
                                mainHandler.post {
                                    this@apply.isEnabled = true
                                    Toast.makeText(
                                        context,
                                        message.ifBlank {
                                            if (success) "Lisans silindi, kullanıcı erişimi kesildi ve anahtar engellendi."
                                            else "Lisans silinemedi."
                                        },
                                        Toast.LENGTH_LONG
                                    ).show()
                                    if (success) renderAdminKeys()
                                }
                            }
                        }
                    )
                }
            }

            row.addView(infoBox); row.addView(copyBtn); row.addView(revokeBtn); row.addView(delBtn)
            adminKeysContainer.addView(row)
        }
    }

    private fun copyToClipboard(text: String) {
        val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cb.setPrimaryClip(ClipData.newPlainText("Lisans Anahtarı", text))
    }

    fun release() {
        if (isReleased) return
        isReleased = true
        galleryLoadGeneration++
        mainHandler.removeCallbacks(tickerRunnable)
        mainHandler.removeCallbacks(restoreQualityRunnable)
        mainHandler.removeCallbacks(hideHudRunnable)
        mainHandler.removeCallbacks(hideWebControlsRunnable)
        mainHandler.removeCallbacks(webRevealFallback)
        mainHandler.removeCallbacks(hideGalleryFullscreenControlsRunnable)
        dismissInRootModal()
        stopAllBackgroundMedia(clearTvPlayback = true)
        flushCookiesAsync()
        webView.destroy()
        carMediaSession?.release(); carMediaSession = null
        exoPlayer?.release(); exoPlayer = null
        filmPlayer?.release(); filmPlayer = null
        radioPlayer?.release(); radioPlayer = null
        galleryPlayer?.release(); galleryPlayer = null
    }

    private fun flushCookiesAsync() {
        Thread {
            CookieManager.getInstance().flush()
        }.apply {
            name = "Oscar-CookieFlush"
            isDaemon = true
            start()
        }
    }
}
