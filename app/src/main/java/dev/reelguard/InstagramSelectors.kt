package dev.reelguard

/**
 * All Instagram UI vocabulary lives here. ID suffixes omit the package and ":id/".
 * The package filter itself is shared by the service XML and Kotlin via strings.xml.
 * Do not use "reel_viewer" alone. Instagram has used that name for Stories.
 */
internal object InstagramSelectors {
    private val reelsTabs = setOf("clips_tab", "reels_tab", "tab_clips", "tab_reels",
        "clips_tab_button", "reels_tab_button")
    private val homeTabs = setOf("feed_tab", "home_tab", "tab_home", "tab_feed", "home_tab_button")
    private val navigation = setOf("tab_bar", "bottom_navigation", "bottom_navigation_bar",
        "tab_bar_container", "bottom_tab_bar")
    private val viewers = setOf("clips_viewer_view_pager", "clips_viewer_viewpager",
        "clips_viewer_pager", "clips_viewer_container", "clips_viewer_root",
        "clips_viewer_video_container", "reels_viewer_container", "reels_viewer_pager")
    private val viewerControls = setOf("clips_viewer_like_button", "clips_viewer_comment_button",
        "clips_viewer_share_button", "clips_viewer_action_bar", "clips_viewer_audio_container",
        "clips_viewer_more_button", "reels_viewer_action_bar", "clips_viewer_ufi")
    private val viewerClasses = setOf("ClipsViewerActivity", "ClipsViewerFragment",
        "ClipsViewerViewPager", "ReelsViewerActivity")
    private val reelNames = setOf("reels", "reels tab", "reels video", "रील्स", "ரீல்ஸ்",
        "リール", "ريلز", "릴스", "vídeos do reels")
    private val homeNames = setOf("home", "home tab", "inicio", "accueil", "startseite",
        "होम", "முகப்பு", "ホーム", "الصفحة الرئيسية", "홈", "início")
    private val viewerNames = setOf("reels viewer", "reel viewer", "reels video player",
        "visor de reels", "lecteur reels", "रील्स व्यूअर")
    private val like = setOf("like", "unlike", "me gusta", "j’aime", "gefällt mir", "पसंद करें")
    private val comment = setOf("comment", "comments", "comentar", "commenter", "kommentieren", "टिप्पणी करें")
    private val share = setOf("share", "send", "compartir", "partager", "teilen", "शेयर करें")

    // A text label alone is insufficient authorization to click something on the user's behalf.
    fun isHomeId(id: String) = id in homeTabs

    private fun label(description: String) = description.substringBefore(',').trim().lowercase()
    data class Box(val left: Int, val top: Int, val right: Int, val bottom: Int) {
        val width get() = right - left
        val height get() = bottom - top
        val centerX get() = left + width / 2
        val centerY get() = top + height / 2
    }
    data class Parent(val nav: Boolean = false, val button: Box? = null, val selected: Boolean = false)
    data class Result(val viewer: Boolean, val tab: Box?, val home: Box?, val homeSelected: Boolean)

    class Scan(private val screen: Box, eventClass: String = "") {
        private var strong = eventClass.substringAfterLast('.') in viewerClasses
        private var selected = false
        private var homeSelected = false
        private var tab: Box? = null
        private var home: Box? = null
        private val controls = mutableSetOf<String>()
        private var heading = false
        private var actions = 0

        fun visit(id: String, description: String, type: String, box: Box, clickable: Boolean,
                  isSelected: Boolean, parent: Parent): Parent {
            val name = if (description.length <= 100) label(description) else ""
            val wide = box.width >= screen.width * .65
            val large = wide && box.height >= screen.height * .55
            if (large && (id in viewers || name in viewerNames || type.substringAfterLast('.') in viewerClasses))
                strong = true
            if (id in viewerControls) controls += id
            val y = box.centerY - screen.top
            val x = box.centerX - screen.left
            if (y < screen.height * .20 && name in reelNames) heading = true
            // A vertical action rail and a Reels heading together are useful on ID-less layouts.
            if ((x > screen.width * .79 || x < screen.width * .21) &&
                y > screen.height * .25 && y < screen.height * .90) {
                actions = actions or when (name) {
                    in like -> 1
                    in comment -> 2
                    in share -> 4
                    else -> 0
                }
            }
            val nav = parent.nav || id in navigation
            val small = box.width in 1..(screen.width / 3) &&
                box.height in 1..(screen.height / 6) && y > screen.height * .78
            val button = parent.button ?: box.takeIf { small && clickable }
            val active = isSelected || parent.selected
            if (small) {
                val credible = nav || (button != null && y >= screen.height * .89)
                when {
                    id in reelsTabs || (credible && name in reelNames) -> {
                        tab = button ?: box
                        tabFromId = id in reelsTabs
                        selected = selected || active
                    }
                    id in homeTabs || (credible && name in homeNames) -> {
                        home = button ?: box
                        homeSelected = homeSelected || active
                    }
                }
            }
            return Parent(nav, button, small && active)
        }

        val decisive get() = strong || selected || controls.size >= 2
        val homeBounds get() = home

        fun result(): Result {
            val viewer = decisive ||
                (heading && actions == 7 && !homeSelected)
            // Require a matching Home button before trusting description-only navigation.
            return Result(viewer, tab?.takeIf { home != null || tabFromId }, home, homeSelected)
        }

        private var tabFromId = false
    }
}
