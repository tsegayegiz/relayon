package com.relayon.app.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * English / Amharic UI text. English is the key; Amharic comes from [AM].
 * The language is snapshot state, so every screen re-renders as soon as it changes.
 * Placeholders like {n} are filled by [trf].
 */
object Lang {
    var amharic by mutableStateOf(false)
}

fun tr(en: String): String = if (Lang.amharic) AM[en] ?: en else en

fun trf(en: String, vararg args: Pair<String, Any>): String {
    var s = tr(en)
    for ((k, v) in args) s = s.replace("{$k}", v.toString())
    return s
}

/** Counted text: English singular/plural, Amharic from the [key] entry (Amharic needs no plural form). */
fun trp(key: String, n: Int, one: String, many: String): String =
    if (Lang.amharic) trf(key, "n" to n) else (if (n == 1) one else many).replace("{n}", n.toString())

private val AM: Map<String, String> = mapOf(
    // Intro & navigation
    "Every payment, relayed." to "እያንዳንዱ ክፍያ፣ ወዲያው ይደርሳል።",
    "BANK SMS · STAFF SMS · TELEGRAM" to "የባንክ SMS · ለሰራተኛ SMS · ቴሌግራም",
    "Home" to "መነሻ",
    "Activity" to "እንቅስቃሴ",
    "Settings" to "ቅንብሮች",

    // Onboarding
    "Get started" to "እንጀምር",
    "Continue" to "ቀጥል",
    "Open dashboard" to "ዳሽቦርድ ክፈት",
    "Skip" to "ዝለል",
    "Payments,\nrelayed." to "ክፍያዎች፣\nወዲያው ይደርሳሉ።",
    "When a customer pays, your bank sends an SMS to this phone. Relayon forwards it to your staff in seconds, automatically." to
        "ደንበኛ ሲከፍል ባንኩ ወደዚህ ስልክ SMS ይልካል። Relayon በሰከንዶች ውስጥ በራሱ ለሰራተኞችዎ ያስተላልፈዋል።",
    "SMS to staff" to "SMS ለሰራተኞች",
    "Straight from this phone's SIM. Works without internet." to "በቀጥታ ከዚህ ስልክ ሲም። ያለ ኢንተርኔት ይሰራል።",
    "Telegram group" to "የቴሌግራም ግሩፕ",
    "Posted with amount, payer and reference." to "ከመጠኑ፣ ከከፋዩ እና ከማጣቀሻ ቁጥሩ ጋር ይለጠፋል።",
    "Never lost" to "አይጠፋም",
    "Saved first, then retried until it's delivered." to "መጀመሪያ ይቀመጣል፣ እስኪደርስ ድረስ ደግሞ ይሞከራል።",
    "Fake-SMS warning" to "የሐሰት SMS ማስጠንቀቂያ",
    "Flags payment messages that don't come from a bank." to "ከባንክ ያልመጡ የክፍያ መልዕክቶችን ያሳውቃል።",
    "Allow access" to "ፈቃድ ይስጡ",
    "Relayon needs these to see bank SMS and forward them." to "Relayon የባንክ SMS ለማየትና ለማስተላለፍ እነዚህ ያስፈልጉታል።",
    "Keep it running" to "ሁልጊዜ እንዲሰራ",
    "So forwarding works with the screen off and the app closed." to "ስክሪኑ ጠፍቶና አፑ ተዘግቶም ማስተላለፍ እንዲቀጥል።",
    "Staff phones" to "የሰራተኛ ስልኮች",
    "Who should get an SMS when a payment arrives?" to "ክፍያ ሲገባ SMS ማን ይድረሰው?",
    "Payments are also posted to your private staff group." to "ክፍያዎች ወደ የግል የሰራተኞች ግሩፕም ይለጠፋሉ።",
    "You're live." to "ዝግጁ ነዎት።",
    "You can close the app now. Relayon wakes up on its own whenever a bank SMS arrives." to
        "አሁን አፑን መዝጋት ይችላሉ። የባንክ SMS በመጣ ቁጥር Relayon በራሱ ይነሳል።",
    "SMS access" to "የSMS ፈቃድ",
    "Ready" to "ዝግጁ",
    "Not allowed" to "አልተፈቀደም",
    "Background" to "ከበስተጀርባ",
    "Unrestricted" to "ያልተገደበ",
    "May be paused by Android" to "አንድሮይድ ሊያቆመው ይችላል",
    "Staff SMS" to "SMS ለሰራተኞች",
    "No numbers yet" to "እስካሁን ቁጥር የለም",
    "{n} number(s)" to "{n} ቁጥር",
    "Telegram" to "ቴሌግራም",
    "Not connected" to "አልተገናኘም",
    "Language" to "ቋንቋ",

    // Permissions & battery
    "Read incoming bank SMS" to "የሚገቡ የባንክ SMS ማንበብ",
    "Only bank senders are used. Personal messages are ignored." to "የባንክ ላኪዎች ብቻ ይታያሉ። የግል መልዕክቶች አይነኩም።",
    "Send SMS to your staff" to "ለሰራተኞች SMS መላክ",
    "Forwards go out from this phone's SIM." to "መልዕክቶቹ ከዚህ ስልክ ሲም ይላካሉ።",
    "Notifications" to "ማሳወቂያዎች",
    "Warns you about fake payment SMS and problems." to "ስለ ሐሰተኛ የክፍያ SMS እና ችግሮች ያስጠነቅቅዎታል።",
    "See your SIM cards" to "ሲም ካርዶችዎን ማየት",
    "So you can choose which SIM sends the forwards." to "መልዕክቱን የትኛው ሲም እንደሚልክ ለመምረጥ።",
    "Allow permissions" to "ፈቃዶችን ፍቀድ",
    "Android blocked the SMS permission" to "አንድሮይድ የSMS ፈቃዱን ከልክሏል",
    "Apps installed from a file need one extra step. Open App info, tap ⋮ in the top-right corner, choose “Allow restricted settings”, then come back and tap Allow again." to
        "ከፋይል የተጫኑ አፖች አንድ ተጨማሪ እርምጃ ያስፈልጋቸዋል። App info ይክፈቱ፣ ከላይ በቀኝ ⋮ ይንኩ፣ “Allow restricted settings” ይምረጡ፣ ከዚያ ተመልሰው ፍቀድ ይንኩ።",
    "Open App info" to "App info ክፈት",
    "Unrestricted battery" to "ያልተገደበ ባትሪ",
    "Android won't put Relayon to sleep." to "አንድሮይድ Relayonን አያስተኛውም።",
    "Allow background use" to "ከበስተጀርባ እንዲሰራ ፍቀድ",
    "Auto-start on {brand}" to "{brand} ላይ በራስ መጀመር",
    "Your phone maker has its own switch." to "የስልክዎ አምራች የራሱ ማብሪያ አለው።",
    "Open phone settings" to "የስልክ ቅንብሮችን ክፈት",

    // Staff numbers
    "Staff phone number" to "የሰራተኛ ስልክ ቁጥር",
    "Enter a number like 0911223344" to "እንደ 0911223344 ያለ ቁጥር ያስገቡ",
    "Already added" to "አስቀድሞ ተጨምሯል",
    "Each payment SMS is forwarded to every number here. Normal SMS charges apply on this phone's SIM." to
        "እያንዳንዱ የክፍያ SMS እዚህ ላሉት ቁጥሮች ሁሉ ይላካል። መደበኛ የSMS ክፍያ በዚህ ስልክ ሲም ላይ ይታሰባል።",
    "Remove" to "አስወግድ",

    // Telegram setup
    "Connect your bot" to "ቦትዎን ያገናኙ",
    "Change" to "ቀይር",
    "In Telegram, open @BotFather, send /newbot and follow the steps. Copy the token it gives you and paste it here." to
        "በቴሌግራም @BotFather ይክፈቱ፣ /newbot ይላኩና ደረጃዎቹን ይከተሉ። የሚሰጥዎትን ቶከን ቀድተው እዚህ ይለጥፉ።",
    "Bot token" to "የቦት ቶከን",
    "Verify token" to "ቶከኑን አረጋግጥ",
    "Choose the group" to "ግሩፑን ይምረጡ",
    "Send test message" to "የሙከራ መልዕክት ላክ",
    "Add your bot to the private staff group, then send /relayon in that group. Come back and tap Find group." to
        "ቦትዎን ወደ የግል የሰራተኞች ግሩፕ ያክሉ፣ ከዚያ በግሩፑ ውስጥ /relayon ይላኩ። ተመልሰው ግሩፕ ፈልግ ይንኩ።",
    "Find group" to "ግሩፕ ፈልግ",
    "No group found yet. Send /relayon in the group, then try again." to "እስካሁን ግሩፕ አልተገኘም። በግሩፑ /relayon ልከው እንደገና ይሞክሩ።",
    "Use" to "ተጠቀም",

    // Home
    "Online" to "መስመር ላይ",
    "Offline · SMS only" to "ከመስመር ውጭ · SMS ብቻ",
    "Relaying" to "እያስተላለፈ ነው",
    "Relaying, with warnings" to "እያስተላለፈ ነው፣ ከማስጠንቀቂያ ጋር",
    "Not relaying" to "እያስተላለፈ አይደለም",
    "Watching for bank payment SMS. You can close the app." to "የባንክ ክፍያ SMS እየጠበቀ ነው። አፑን መዝጋት ይችላሉ።",
    "{n} thing(s) to check below." to "ከታች የሚታዩ {n} ነገሮች አሉ።",
    "Fix the problem below to start forwarding." to "ማስተላለፍ እንዲጀምር ከታች ያለውን ችግር ያስተካክሉ።",
    "Payments today" to "የዛሬ ክፍያዎች",
    "Received (ETB)" to "የተቀበሉት (ብር)",
    "Waiting" to "በመጠባበቅ ላይ",
    "Last 7 days" to "ያለፉት 7 ቀናት",
    "This week" to "በዚህ ሳምንት",
    "SMS permission is off. Nothing can be forwarded." to "የSMS ፈቃድ ጠፍቷል። ምንም ማስተላለፍ አይቻልም።",
    "No staff phone or Telegram group yet." to "እስካሁን የሰራተኛ ስልክ ወይም የቴሌግራም ግሩፕ የለም።",
    "Android may pause Relayon to save battery." to "አንድሮይድ ባትሪ ለመቆጠብ Relayonን ሊያቆመው ይችላል።",
    "Telegram is not connected." to "ቴሌግራም አልተገናኘም።",
    "{n} forward(s) failed. Open Activity to retry." to "{n} መልዕክት አልደረሰም። እንደገና ለመሞከር እንቅስቃሴን ይክፈቱ።",
    "Fix" to "አስተካክል",
    "Set up" to "አዘጋጅ",
    "Connect" to "አገናኝ",
    "View" to "እይ",
    "Forwarding to" to "የሚተላለፍበት",
    "Turned off" to "ጠፍቷል",
    "Connected" to "ተገናኝቷል",
    "Recent" to "የቅርብ ጊዜ",
    "See all" to "ሁሉንም እይ",
    "Waiting for the first payment" to "የመጀመሪያውን ክፍያ በመጠበቅ ላይ",
    "Bank payment SMS will show up here. To try it now, go to Settings → Send a test payment." to
        "የባንክ ክፍያ SMS እዚህ ይታያሉ። አሁን ለመሞከር ወደ ቅንብሮች → የሙከራ ክፍያ ላክ ይሂዱ።",
    "New payment" to "አዲስ ክፍያ",

    // Activity
    "All" to "ሁሉም",
    "Delivered" to "ደርሷል",
    "Failed" to "አልደረሰም",
    "Flagged" to "የተጠረጠሩ",
    "Today" to "ዛሬ",
    "Yesterday" to "ትላንት",
    "7 days" to "7 ቀናት",
    "30 days" to "30 ቀናት",
    "Search amount, name or reference" to "መጠን፣ ስም ወይም ማጣቀሻ ይፈልጉ",
    "Nothing yet" to "እስካሁን ምንም የለም",
    "Nothing here" to "እዚህ ምንም የለም",
    "Forwarded payments will be listed here, newest first." to "የተላለፉ ክፍያዎች አዲሱ መጀመሪያ ሆኖ እዚህ ይዘረዘራሉ።",
    "Payment received" to "ክፍያ ደርሷል",
    "Money sent" to "ገንዘብ ተልኳል",
    "Possible fake SMS" to "ሐሰተኛ ሊሆን የሚችል SMS",
    "Bank message" to "የባንክ መልዕክት",
    "Test" to "ሙከራ",
    "Payer" to "ከፋይ",
    "Reference" to "ማጣቀሻ",
    "Original message" to "ዋናው መልዕክት",
    "Deliveries" to "መላኪያዎች",
    "Sending" to "በመላክ ላይ",
    "{n} attempts" to "{n} ሙከራዎች",
    "No destinations were set up when this arrived." to "ይህ ሲመጣ ምንም መድረሻ አልተዘጋጀም ነበር።",
    "Retry failed" to "ያልደረሱትን እንደገና ሞክር",
    "Copy message" to "መልዕክቱን ቅዳ",
    "Share receipt" to "ደረሰኙን አጋራ",
    "Receipt" to "ደረሰኝ",
    "Time" to "ሰዓት",
    "Bank" to "ባንክ",
    "From" to "ከ",

    // Settings
    "Forwarding" to "ማስተላለፍ",
    "Forward from this phone's SIM" to "ከዚህ ስልክ ሲም አስተላልፍ",
    "Staff numbers" to "የሰራተኛ ቁጥሮች",
    "None yet" to "እስካሁን የለም",
    "Post to the staff group" to "ወደ ሰራተኞች ግሩፕ ለጥፍ",
    "Short SMS summary" to "አጭር የSMS ማጠቃለያ",
    "1 SMS with amount, payer and reference. Avoids network filtering" to "መጠን፣ ከፋይና ማጣቀሻ ያለው 1 SMS። በኔትወርክ እንዳይታገድ ይረዳል",
    "Bank name in SMS" to "የባንክ ስም በSMS ውስጥ",
    "Adds [CBE] before the forwarded text" to "ከመልዕክቱ በፊት [CBE] ይጨምራል",
    "Sending SIM" to "የሚልከው ሲም",
    "Auto (same SIM as the bank SMS)" to "በራስ (የባንክ SMS የመጣበት ሲም)",
    "Banks & safety" to "ባንኮችና ደህንነት",
    "Bank senders" to "የባንክ ላኪዎች",
    "{n} active" to "{n} ንቁ",
    "Incoming money only" to "ገቢ ገንዘብ ብቻ",
    "Don't forward money you send or withdraw" to "የሚልኩትን ወይም የሚያወጡትን ገንዘብ አታስተላልፍ",
    "Warn about fake SMS" to "ስለ ሐሰተኛ SMS አስጠንቅቅ",
    "Flag payment texts from normal numbers" to "ከተራ ቁጥሮች የመጡ የክፍያ መልዕክቶችን ጠቁም",
    "One-time codes are never forwarded" to "የአንድ ጊዜ ኮዶች በፍጹም አይተላለፉም",
    "Login and transfer codes stay on this phone" to "የመግቢያና የማስተላለፊያ ኮዶች በዚህ ስልክ ይቆያሉ",
    "Reliability" to "አስተማማኝነት",
    "Permissions & battery" to "ፈቃዶችና ባትሪ",
    "All good" to "ሁሉም ደህና ነው",
    "Needs attention" to "ትኩረት ይፈልጋል",
    "Daily check-in" to "የዕለት ሪፖርት",
    "A morning “Relayon is running” post in Telegram" to "ጠዋት በቴሌግራም “Relayon እየሰራ ነው” የሚል መልዕክት",
    "Send a test payment" to "የሙከራ ክፍያ ላክ",
    "A fake CBE payment, marked TEST everywhere" to "በሁሉም ቦታ TEST ተብሎ የሚታይ የሙከራ CBE ክፍያ",
    "Appearance" to "ገጽታ",
    "Day mode" to "የቀን ገጽታ",
    "White background for bright shops" to "ለብሩህ ሱቆች ነጭ ዳራ",
    "Security" to "ደህንነት",
    "Settings PIN" to "የቅንብሮች ፒን",
    "On. Staff can't change where payments go" to "በርቷል። ሰራተኞች የክፍያ መድረሻን መቀየር አይችሉም",
    "Off" to "ጠፍቷል",
    "Up to 5 phones get every payment SMS." to "እስከ 5 ስልኮች እያንዳንዱን የክፍያ SMS ይቀበላሉ።",
    "Your bot token is encrypted on this phone and only ever sent to Telegram." to "የቦትዎ ቶከን በዚህ ስልክ ላይ ተመስጥሯል፤ የሚላከውም ወደ ቴሌግራም ብቻ ነው።",
    "Everything Relayon needs to work in the background." to "Relayon ከበስተጀርባ ለመስራት የሚያስፈልገው ሁሉ።",
    "Only SMS from these senders are forwarded. If your bank's messages don't show up, add the exact sender name you see in your SMS app." to
        "ከእነዚህ ላኪዎች የሚመጡ SMS ብቻ ይተላለፋሉ። የባንክዎ መልዕክቶች ካልታዩ በSMS አፕዎ ላይ የሚያዩትን የላኪ ስም በትክክል ያክሉ።",
    "Add a sender" to "ላኪ ጨምር",
    "Bank name" to "የባንክ ስም",
    "Sender shown in SMS app" to "በSMS አፕ ላይ የሚታየው ላኪ",
    "Add sender" to "ላኪ ጨምር",
    "Stops staff from changing where payments are forwarded." to "ሰራተኞች ክፍያዎች የሚተላለፉበትን እንዳይቀይሩ ያደርጋል።",
    "A PIN is set" to "ፒን ተቀምጧል",
    "Remove PIN" to "ፒን አስወግድ",
    "Choose a 4-digit PIN" to "ባለ 4 አሃዝ ፒን ይምረጡ",
    "Enter it again" to "እንደገና ያስገቡት",
    "PINs didn't match. Try again." to "ፒኖቹ አልተመሳሰሉም። እንደገና ይሞክሩ።",
    "Enter PIN" to "ፒን ያስገቡ",
    "Wrong PIN" to "የተሳሳተ ፒን",
    "Settings are locked by the owner" to "ቅንብሮች በባለቤቱ ተቆልፈዋል",
    "Use fingerprint" to "የጣት አሻራ ተጠቀም",
    "Unlock Relayon settings" to "የRelayon ቅንብሮችን ክፈት",
    "Choose which SIM sends forwards to your staff. Test each one to see which works." to
        "ለሰራተኞች መልዕክት የሚልከውን ሲም ይምረጡ። የሚሰራውን ለማወቅ እያንዳንዱን ይሞክሩ።",
    "Send test SMS" to "የሙከራ SMS ላክ",
    "Add a staff number first" to "መጀመሪያ የሰራተኛ ቁጥር ያክሉ",
    "Allow Relayon to see your SIM cards to choose one." to "ሲም ለመምረጥ Relayon ሲም ካርዶችዎን እንዲያይ ይፍቀዱ።",
    "Allow" to "ፍቀድ",
    "Back" to "ተመለስ",
    "SIM cards" to "ሲም ካርዶች",
    "Choose which SIM to watch for bank SMS, and which SIM sends forwards to your staff." to
        "የባንክ SMS የሚጠበቅበትን ሲም እና ለሰራተኞች የሚልከውን ሲም ይምረጡ።",
    "Watch bank SMS on" to "የባንክ SMS የሚጠበቅበት",
    "All SIM cards" to "ሁሉም ሲም ካርዶች",
    "Pick the SIM registered with your bank. Bank SMS on other SIMs are ignored." to
        "በባንክዎ የተመዘገበውን ሲም ይምረጡ። በሌሎች ሲሞች የሚመጡ የባንክ SMS ችላ ይባላሉ።",
    "Send forwards from" to "መልዕክት የሚላክበት",
    "Same SIM the bank SMS came in on" to "የባንክ SMS የመጣበት ሲም",
    "Use a SIM with an SMS package. Tap Send test SMS to check it works." to
        "የSMS ጥቅል ያለው ሲም ይጠቀሙ። መስራቱን ለማረጋገጥ የሙከራ SMS ላክ ይንኩ።",
    "Watch" to "መጠበቂያ",
    "Send" to "መላኪያ",
    "Same SIM" to "ያው ሲም",
    "Only a warning on this phone. Never forwarded" to "በዚህ ስልክ ላይ ማስጠንቀቂያ ብቻ። በፍጹም አይተላለፍም",
    "What staff receive" to "ሰራተኞች የሚቀበሉት",
    "About" to "ስለ አፑ",
    "End-of-day summary" to "የቀኑ መጨረሻ ማጠቃለያ",
    "Payments and total, by SMS to staff and in Telegram" to "ክፍያዎችና ድምር፣ ለሰራተኞች በSMS እና በቴሌግራም",
    "Check for updates" to "አዲስ ስሪት ፈልግ",
    "Relayon is up to date" to "Relayon የቅርብ ጊዜው ስሪት ነው",
    "Couldn't check for updates. Check the internet and try again." to "አዲስ ስሪት መፈለግ አልተቻለም። ኢንተርኔቱን አረጋግጠው እንደገና ይሞክሩ።",
    "Download failed. Check the internet and try again." to "ማውረድ አልተሳካም። ኢንተርኔቱን አረጋግጠው እንደገና ይሞክሩ።",
    "Required update" to "አስፈላጊ ዝማኔ",
    "Update available" to "አዲስ ዝማኔ አለ",
    "What's new" to "አዲስ ነገሮች",
    "Downloading…" to "በማውረድ ላይ…",
    "Tap Install on the next screen. Your settings and history are kept." to "በሚቀጥለው ገጽ Install ይንኩ። ቅንብሮችዎና ታሪክዎ ይቆያሉ።",
    "Open installer again" to "መጫኛውን እንደገና ክፈት",
    "Android needs your OK once: switch on “Allow from this source” for Relayon, then come back." to
        "አንድሮይድ አንድ ጊዜ ፈቃድዎን ይፈልጋል፦ ለRelayon “Allow from this source” ያብሩ፣ ከዚያ ይመለሱ።",
    "Open setting" to "ቅንብሩን ክፈት",
    "Try again" to "እንደገና ሞክር",
    "Later" to "በኋላ",
    "Update now" to "አሁን አዘምን",
    "{mb} MB download" to "{mb} MB ማውረድ",
    "Updated to Relayon {v}" to "ወደ Relayon {v} ተዘምኗል",
)
