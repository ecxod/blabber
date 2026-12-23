# Floating main navigation

Android has four labelled top-level destinations, in the same order as Blabber on iPhone:
Calls, Chats, Contacts and You (German: Anrufe, Chats, Kontakte, Du).

`FloatingNavigation` adds a native Material navigation bar in a rounded, elevated card.
It follows the existing app theme, caps its width on tablets, and reserves space for
content and floating action buttons. The bar is hidden while the keyboard is visible
and in a phone's open conversation. The tablet's two-pane chat view retains it.
Existing system-bar inset handling stays in `AndroidWindowInsets`.

Chats remains the existing single-task activity. Auxiliary tab roots finish when
switching tabs, so repeated switches do not grow the activity stack. Back from an
auxiliary root returns to Chats. Contact pickers used by other flows keep their
existing behaviour; only the main Contacts tab displays the floating navigation.

Calls reads up to 500 existing, non-deleted RTP session messages across accounts,
newest first, on a background executor. It uses no database migration and does not
mark conversations read. Each entry opens its chat; the explicit phone button uses
the existing microphone permission and single-call checks. Disabled or removed
accounts are handled without starting a call. This is the history retained in the
local chat database, not an independently synchronized call log.

You shows the user's existing accounts and provides a Settings button. Account
editing and the existing Settings screens remain available through their normal
activities. The main tab does not expose account enable/disable switches.

`FloatingNavigationTest` covers menu order, reselection, tab intents, preservation of
Chats as the base activity and releasing content space when hidden, on Android API
23 and 36. `CallHistoryTest` covers ordering, account identity, direction, duration,
limits and excluding deleted/text messages using an isolated SQLite database.
