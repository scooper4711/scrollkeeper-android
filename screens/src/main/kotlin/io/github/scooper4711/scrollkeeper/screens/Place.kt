package io.github.scooper4711.scrollkeeper.screens

/** The pages, each over the one before it. */
enum class Page { Library, Accounts, SignIn, Settings }

/** What is open over the page. */
enum class Sheet { None, Scopes, Filters, Downloads, Sorting, About }

/** Where the user is: the page, the title whose details are open, and what lies over them. */
data class Place(val page: Page = Page.Library, val titleID: String = "", val sheet: Sheet = Sheet.None) {
    /** Whether Back has something to close here, rather than leave the app. */
    fun canGoBack(layout: WindowLayout): Boolean =
        sheet != Sheet.None || page != Page.Library || (titleID.isNotEmpty() && !layout.keepsDetailsOpen)

    /** One step back: what lies on top first, then the page, then the title's details. */
    fun back(): Place = when {
        sheet != Sheet.None -> copy(sheet = Sheet.None)
        page == Page.SignIn -> copy(page = Page.Accounts)
        page != Page.Library -> copy(page = Page.Library)
        else -> copy(titleID = "")
    }
}

/** How the window lays out the scopes, the library and a title's details. */
enum class WindowLayout {
    /** A phone: the details cover the library, and the scopes are a sheet. */
    OneColumn,

    /** A tablet held upright: the details open beside the library, and the scopes are a sheet. */
    TwoColumns,

    /** A tablet on its side: the scopes, the library and the details, always. */
    ThreeColumns;

    val keepsDetailsOpen: Boolean
        get() = this == ThreeColumns

    companion object {
        /** The narrowest window, in dp, with the details beside the library: Material's medium width. */
        const val TWO_COLUMNS_WIDTH = 600

        /** The narrowest with the scopes too: 240 for them, 340 for the details and the rest for the library. */
        const val THREE_COLUMNS_WIDTH = 1000

        /** The layout of a window this wide. Larger text needs wider columns, so it counts as a narrower window. */
        fun of(widthDp: Int, fontScale: Float): WindowLayout {
            val room = if (fontScale > 1) widthDp / fontScale else widthDp.toFloat()
            return when {
                room >= THREE_COLUMNS_WIDTH -> ThreeColumns
                room >= TWO_COLUMNS_WIDTH -> TwoColumns
                else -> OneColumn
            }
        }
    }
}
