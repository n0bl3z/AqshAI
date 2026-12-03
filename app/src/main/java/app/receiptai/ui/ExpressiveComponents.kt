package app.receiptai.ui

import android.content.Context
import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.core.content.edit
import app.receiptai.R
import app.receiptai.core.Prefs
import app.receiptai.data.AccountBalance
import app.receiptai.ui.theme.ReceiptTheme
import kotlinx.coroutines.delay
import kotlin.math.abs

/**
 * In-app AqshAI brand mark built from the exact aqshai-logo.svg / launcher icon paths (2048x2048),
 * dynamically coloured from the active MaterialTheme.colorScheme (wallpaper dynamic colour + light/dark).
 */
@Composable
fun AqshLogo(
    modifier: Modifier = Modifier,
    size: Dp = 36.dp,
    contentDescription: String? = null,
) {
    val cs = MaterialTheme.colorScheme
    val trackColor = cs.primaryContainer
    val arcColor = cs.primary
    val markColor = cs.onSurface
    val waveColor = cs.secondary
    val sparkColor = cs.tertiary

    val vector = remember(trackColor, arcColor, markColor, waveColor, sparkColor) {
        ImageVector.Builder(
            name = "AqshLogo",
            defaultWidth = 48.dp,
            defaultHeight = 48.dp,
            viewportWidth = 2048f,
            viewportHeight = 2048f,
        ).apply {
            addPath(
                pathData = addPathNodes("M286,1031 A738,738 0 1,0 1762,1031 A738,738 0 1,0 286,1031 Z"),
                stroke = SolidColor(trackColor),
                strokeLineWidth = 86f,
            )
            addPath(
                pathData = addPathNodes("M1024,293 A738,738 0 0,1 1762,1031"),
                stroke = SolidColor(arcColor),
                strokeLineWidth = 86f,
                strokeLineCap = StrokeCap.Round,
            )
            addPath(
                pathData = addPathNodes(
                    "M720.75,941 H1326.25 A71.75,71.75 0 0,1 1326.25,1084.5 H720.75 A71.75,71.75 0 0,1 720.75,941 Z " +
                        "M952.5,1012 A71,71 0 0,1 1094.5,1012 V1464 A71,71 0 0,1 952.5,1464 Z",
                ),
                fill = SolidColor(markColor),
            )
            addPath(
                pathData = addPathNodes(
                    "M720.75,734.75 L1149.05,734.75 C1220.64,734.75 1232.07,789.45 1345,789.45 L1380,789.45 " +
                        "L1380,823.55 L1345,823.55 C1232.07,823.55 1220.64,878.25 1149.05,878.25 L720.75,878.25 " +
                        "A71.75,71.75 0 0,1 720.75,734.75 Z",
                ),
                fill = SolidColor(waveColor),
            )
            addPath(
                pathData = addPathNodes(
                    "M1444.25,694.32 C1463.16,694.32 1455.27,754.76 1507.75,781.37 " +
                        "C1538.19,796.8 1553.98,794.86 1553.98,806.5 C1553.98,818.14 1538.19,816.2 1507.75,831.63 " +
                        "C1455.27,858.24 1463.16,918.68 1444.25,918.68 C1425.34,918.68 1433.23,858.24 1380.75,831.63 " +
                        "C1350.31,816.2 1334.52,818.14 1334.52,806.5 C1334.52,794.86 1350.31,796.8 1380.75,781.37 " +
                        "C1433.23,754.76 1425.34,694.32 1444.25,694.32 Z",
                ),
                fill = SolidColor(sparkColor),
            )
        }.build()
    }

    Image(
        imageVector = vector,
        contentDescription = contentDescription,
        modifier = modifier.size(size),
    )
}

/**
 * Expressive multi-weight currency display:
 * - Numeric value rendered in the heavy condensed display/title style (tabular numerals).
 * - Currency symbol (`₸`, `₽`, `$`, `KZT`) rendered smaller (~44% of numeral size) and lighter weight
 *   via [buildAnnotatedString] + [SpanStyle], matching the expressive financial reference hierarchy.
 * - Uses [TextAutoSize.StepBased] on single-line text so amounts never overflow or clip at 360dp / 1.3x scale.
 */
@Composable
fun MoneyText(
    cents: Long,
    currency: String,
    style: TextStyle,
    modifier: Modifier = Modifier,
    color: Color = LocalContentColor.current,
    showPlus: Boolean = false,
    minFontSize: TextUnit = 13.sp,
    currencyScale: Float = 0.48f,
) {
    val currencyFont = ReceiptTheme.voices.currencySuffix
    val (numberStr, symbolStr) = remember(cents, currency, showPlus) {
        Formatters.splitMoneyParts(cents, currency, showPlus = showPlus)
    }
    val baseSize = if (style.fontSize != TextUnit.Unspecified) style.fontSize else 24.sp
    // em, not sp: the suffix keeps its ratio when autoSize steps the number down.
    val suffixSize = currencyScale.em
    val effectiveMin = if (minFontSize.value < baseSize.value) minFontSize else (baseSize.value * 0.65f).coerceAtLeast(10f).sp

    val annotated = remember(numberStr, symbolStr, suffixSize, currencyFont, color) {
        buildAnnotatedString {
            append(numberStr)
            if (symbolStr.isNotEmpty()) {
                append("\u2009") // thin space
                withStyle(
                    SpanStyle(
                        fontFamily = currencyFont,
                        fontWeight = FontWeight.Medium,
                        fontSize = suffixSize,
                        letterSpacing = 0.4.sp,
                        color = color.copy(alpha = 0.78f),
                    ),
                ) {
                    append(symbolStr)
                }
            }
        }
    }

    Text(
        text = annotated,
        style = style,
        color = color,
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Ellipsis,
        autoSize = TextAutoSize.StepBased(
            minFontSize = effectiveMin,
            maxFontSize = baseSize,
            stepSize = 1.sp,
        ),
        modifier = modifier,
    )
}

/**
 * Eyebrow / category metadata voice: wide tracking, small-caps feel, distinct from headlines and body.
 */
@Composable
fun EyebrowText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) {
    Text(
        text = text.uppercase(LocalConfiguration.current.locales[0]),
        style = MaterialTheme.typography.labelSmall,
        color = color,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier,
    )
}

/**
 * Standard M3 1.5.0 expanded modal bottom sheet state (replaces deprecated rememberModalBottomSheetState
 * while keeping tall sheets fully expanded above the keyboard).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun rememberExpandedBottomSheetState(): SheetState =
    rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )

/**
 * Tonal round icon button matching the your-mix.png top-bar style with Material 3 Expressive
 * morph-on-press shapes and guaranteed 48dp minimum touch target.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun TonalRoundIconButton(
    onClick: () -> Unit,
    imageVector: ImageVector,
    contentDescription: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerHighest,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
) {
    FilledTonalIconButton(
        onClick = onClick,
        shapes = IconButtonDefaults.shapes(),
        enabled = enabled,
        colors = IconButtonDefaults.filledTonalIconButtonColors(
            containerColor = containerColor,
            contentColor = contentColor,
        ),
        modifier = modifier.minimumInteractiveComponentSize(),
    ) {
        Icon(
            imageVector = imageVector,
            contentDescription = contentDescription,
            modifier = Modifier.size(22.dp),
        )
    }
}

/**
 * Material 3 Expressive connected ToggleButton group (matching the Going / Not Going / Maybe group
 * in expressive-components.png): selected option morphs to a full pill in primary fill, unselected
 * items use connected inner corner radii in surfaceContainerHighest.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun <T> ConnectedChoiceGroup(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
    ) {
        options.forEachIndexed { index, (value, label) ->
            val shapes = when {
                options.size == 1 -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                index == 0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                index == options.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
            }
            ToggleButton(
                checked = selected == value,
                onCheckedChange = { if (it) onSelect(value) },
                enabled = enabled,
                shapes = shapes,
                colors = ToggleButtonDefaults.colors(
                    containerColor = cs.surfaceContainerHighest,
                    contentColor = cs.onSurfaceVariant,
                    checkedContainerColor = cs.primary,
                    checkedContentColor = cs.onPrimary,
                ),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp),
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    autoSize = TextAutoSize.StepBased(minFontSize = 11.sp, maxFontSize = 14.sp, stepSize = 1.sp),
                )
            }
        }
    }
}

/** Rhythmic MaterialShapes palette for category / merchant avatars across lists. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun expressiveAvatarShape(key: String): Shape {
    val polygon = when (abs(key.lowercase().hashCode()) % 8) {
        0 -> MaterialShapes.Cookie9Sided
        1 -> MaterialShapes.Clover4Leaf
        2 -> MaterialShapes.Sunny
        3 -> MaterialShapes.Cookie6Sided
        4 -> MaterialShapes.SoftBurst
        5 -> MaterialShapes.Arch
        6 -> MaterialShapes.Flower
        else -> MaterialShapes.Ghostish
    }
    return polygon.toShape()
}

/** Expressive shape masks for receipt gallery photos (inspired by your-mix.png). */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun expressivePhotoShape(seed: Long): Shape {
    val polygon = when ((abs(seed) % 5L).toInt()) {
        0 -> MaterialShapes.ClamShell
        1 -> MaterialShapes.Arch
        2 -> MaterialShapes.Cookie12Sided
        3 -> MaterialShapes.Slanted
        else -> MaterialShapes.Clover4Leaf
    }
    return polygon.toShape()
}

/** Expressive shape badge for account cards (Cardfolio rhythm). */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun expressiveAccountBadgeShape(accountId: Long, isDefault: Boolean): Shape {
    if (isDefault) return MaterialShapes.Cookie12Sided.toShape()
    val polygon = when ((abs(accountId) % 5L).toInt()) {
        0 -> MaterialShapes.SoftBurst
        1 -> MaterialShapes.Clover4Leaf
        2 -> MaterialShapes.Sunny
        3 -> MaterialShapes.Cookie9Sided
        else -> MaterialShapes.Flower
    }
    return polygon.toShape()
}

/** High-contrast foreground colour (white or deep charcoal) over a vivid account card fill. */
fun onVividColor(background: Color): Color =
    if (background.luminance() > 0.42f) Color(0xFF101815) else Color(0xFFFFFFFF)

/** Checks Android's animator duration scale so motion respects Reduce Motion accessibility settings. */
@Composable
fun rememberAnimationsEnabled(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        runCatching {
            Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f
        }.getOrDefault(true)
    }
}

/** Staggered expressive spring entrance for cards/items; instant when animations are disabled. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun StaggeredEntrance(
    index: Int,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val animationsEnabled = rememberAnimationsEnabled()
    val progress = remember { Animatable(if (animationsEnabled) 0f else 1f) }
    val spatialSpec = MaterialTheme.motionScheme.fastSpatialSpec<Float>()

    LaunchedEffect(animationsEnabled) {
        if (!animationsEnabled) {
            progress.snapTo(1f)
            return@LaunchedEffect
        }
        val staggerMs = (index.coerceIn(0, 6) * 28L)
        if (staggerMs > 0L) delay(staggerMs)
        progress.animateTo(1f, animationSpec = spatialSpec)
    }

    Box(
        modifier = modifier.graphicsLayer {
            val p = progress.value.coerceIn(0f, 1f)
            alpha = p
            translationY = (1f - p) * 20f
        },
    ) {
        content()
    }
}

/** UI-side persistence for the last selected account across quick sheets and editors. */
object LastUsedAccount {
    private const val KEY_LAST_ACCOUNT_ID = "ui_last_account_id"

    fun get(c: Context): Long = Prefs.get(c).getLong(KEY_LAST_ACCOUNT_ID, 0L)

    fun set(c: Context, accountId: Long) {
        Prefs.get(c).edit { putLong(KEY_LAST_ACCOUNT_ID, accountId) }
    }

    /** Picks [preferredId] if present in [accounts], else last used if present, else the default account id. */
    fun resolve(c: Context, accounts: List<AccountBalance>, preferredId: Long = 0L): Long {
        if (preferredId > 0L && accounts.any { it.account.id == preferredId }) return preferredId
        val last = get(c)
        if (last > 0L && accounts.any { it.account.id == last }) return last
        return accounts.firstOrNull { it.account.isDefault }?.account?.id
            ?: accounts.firstOrNull()?.account?.id
            ?: 0L
    }
}

/** Horizontal FilterChip selector for choosing an account in forms and sheets. */
@Composable
fun AccountSelectorRow(
    accounts: List<AccountBalance>,
    selectedAccountId: Long,
    onSelect: (Long) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    if (accounts.isEmpty()) return
    val effectiveSelected = remember(accounts, selectedAccountId) {
        if (selectedAccountId > 0L && accounts.any { it.account.id == selectedAccountId }) {
            selectedAccountId
        } else {
            accounts.firstOrNull { it.account.isDefault }?.account?.id ?: accounts.first().account.id
        }
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (ab in accounts) {
            val acc = ab.account
            val title = buildString {
                append(acc.name)
                if (acc.cardLast4.isNotBlank()) append(" ••${acc.cardLast4}")
            }
            FilterChip(
                selected = acc.id == effectiveSelected,
                onClick = { onSelect(acc.id) },
                enabled = enabled,
                leadingIcon = {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(Color(acc.color)),
                    )
                },
                label = {
                    Text(
                        text = title,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
            )
        }
    }
}

/** Formats bank + last4 into a concise readable subtitle like "Kaspi · •••• 0809". */
fun formatAccountSubtitle(bank: String, cardLast4: String, typeLabel: String): String =
    buildList {
        if (bank.isNotBlank()) add(bank.trim()) else add(typeLabel)
        if (cardLast4.isNotBlank()) add("•••• ${cardLast4.trim()}")
    }.joinToString(" · ")

@Composable
fun accountTypeLabel(type: String): String = when (type) {
    app.receiptai.data.AccountType.CASH -> stringResource(R.string.account_type_cash)
    app.receiptai.data.AccountType.DEPOSIT -> stringResource(R.string.account_type_deposit)
    else -> stringResource(R.string.account_type_card)
}
