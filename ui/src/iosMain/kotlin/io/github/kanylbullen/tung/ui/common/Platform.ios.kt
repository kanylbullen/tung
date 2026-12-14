package io.github.kanylbullen.tung.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSCalendar
import platform.Foundation.NSCaseInsensitiveSearch
import platform.Foundation.NSMakeRange
import platform.Foundation.NSString
import platform.Foundation.compare
import platform.Foundation.create
import platform.Foundation.NSCalendarUnitYear
import platform.Foundation.NSDate
import platform.Foundation.NSDateComponents
import platform.Foundation.NSDateFormatter
import platform.Foundation.NSLocale
import platform.Foundation.NSNumber
import platform.Foundation.NSNumberFormatter
import platform.Foundation.NSNumberFormatterDecimalStyle
import platform.Foundation.NSNumberFormatterPercentStyle
import platform.Foundation.autoupdatingCurrentLocale
import platform.Foundation.dateWithTimeIntervalSince1970
import platform.Foundation.decimalSeparator
import kotlin.math.roundToLong
import kotlinx.datetime.LocalDate
import platform.UIKit.UIApplication
import platform.UIKit.UISelectionFeedbackGenerator

/**
 * The catalogue's names on the iPhone: `MainViewController` provides the
 * container's lookup (`core.json`'s name for a key in the app's language),
 * the same one `IosPlatform.exerciseName` uses, so every screen names an
 * exercise alike. Without a provider (previews) there is none.
 */
val LocalCatalogueName = staticCompositionLocalOf<(key: String) -> String?> { { null } }

/** A catalogue exercise in the app's language (from `core.json`, the iPhone has no `ex_*` resources), else the name it was given. */
@Composable
actual fun exerciseDisplayName(nameKey: String?, name: String): String =
    nameKey?.let(LocalCatalogueName.current) ?: name

@Composable
actual fun rememberTickHaptic(): () -> Unit {
    val generator = remember { UISelectionFeedbackGenerator() }
    return remember(generator) { { generator.selectionChanged() } }
}

/** One formatter in the current locale, made once: they are costly to create, and safe to share. */
private val percentFormat: NSNumberFormatter by lazy {
    NSNumberFormatter().apply { numberStyle = NSNumberFormatterPercentStyle }
}

actual fun localPercent(fraction: Double): String =
    percentFormat.stringFromNumber(NSNumber(fraction)) ?: "${(fraction * 100).toInt()}%"

// The autoupdating locale follows a language change without a new formatter.
private val weekdayFormat: NSDateFormatter by lazy {
    NSDateFormatter().apply { locale = NSLocale.autoupdatingCurrentLocale }
}

actual fun weekdayName(isoWeekday: Int, style: WeekdayStyle, capitalized: Boolean): String {
    val symbols = when (style) {
        WeekdayStyle.NARROW -> weekdayFormat.veryShortStandaloneWeekdaySymbols
        WeekdayStyle.SHORT -> weekdayFormat.shortStandaloneWeekdaySymbols
        WeekdayStyle.FULL -> weekdayFormat.standaloneWeekdaySymbols
    }
    // Foundation's lists start on Sunday; ISO weekday 7 is Sunday.
    val name = symbols[isoWeekday % 7] as String
    return if (capitalized) name.replaceFirstChar { it.uppercase() } else name
}

private val volumeFormat: NSNumberFormatter by lazy {
    NSNumberFormatter().apply {
        locale = NSLocale.autoupdatingCurrentLocale
        numberStyle = NSNumberFormatterDecimalStyle
        maximumFractionDigits = 0u
    }
}

actual fun localWholeNumber(value: Double): String =
    volumeFormat.stringFromNumber(NSNumber(value.roundToLong().toDouble())) ?: value.roundToLong().toString()

internal actual fun dateText(epochMillis: Long, pattern: String, patternWithYear: String): String {
    val date = NSDate.dateWithTimeIntervalSince1970(epochMillis / 1000.0)
    val calendar = NSCalendar.currentCalendar
    val sameYear = calendar.component(NSCalendarUnitYear, fromDate = date) == calendar.component(NSCalendarUnitYear, fromDate = NSDate())
    val chosen = if (sameYear) pattern else patternWithYear
    val formatter = dateFormats.getOrPut(chosen) {
        NSDateFormatter().apply {
            locale = NSLocale.autoupdatingCurrentLocale
            dateFormat = chosen
        }
    }
    return formatter.stringFromDate(date).replaceFirstChar { it.uppercase() }
}

// One formatter per pattern: a list of workout rows asks for the same two on every recomposition.
private val dateFormats = mutableMapOf<String, NSDateFormatter>()

actual fun decimalSeparator(): Char = NSLocale.autoupdatingCurrentLocale.decimalSeparator.firstOrNull() ?: '.'

@Composable
actual fun KeepScreenOn() {
    DisposableEffect(Unit) {
        UIApplication.sharedApplication.idleTimerDisabled = true
        onDispose { UIApplication.sharedApplication.idleTimerDisabled = false }
    }
}

actual fun skeletonDate(date: LocalDate, skeleton: String): String {
    val locale = NSLocale.autoupdatingCurrentLocale
    val components = NSDateComponents().apply {
        year = date.year.toLong()
        month = date.monthNumber.toLong()
        day = date.dayOfMonth.toLong()
        hour = 12
    }
    val nsDate = NSCalendar.currentCalendar.dateFromComponents(components) ?: return date.toString()
    val pattern = NSDateFormatter.dateFormatFromTemplate(skeleton, 0u, locale) ?: skeleton
    val formatter = skeletonFormats.getOrPut(pattern) {
        NSDateFormatter().apply {
            this.locale = locale
            dateFormat = pattern
        }
    }
    return formatter.stringFromDate(nsDate)
}

private val skeletonFormats = mutableMapOf<String, NSDateFormatter>()

@OptIn(BetaInteropApi::class, ExperimentalForeignApi::class)
actual fun nameOrder(languageTag: String): Comparator<String> {
    val locale = NSLocale(localeIdentifier = languageTag)
    return Comparator { a, b ->
        NSString.create(string = a).compare(b, options = NSCaseInsensitiveSearch, range = NSMakeRange(0u, a.length.toULong()), locale = locale).toInt()
    }
}

actual val compactTabBar: Boolean = true
