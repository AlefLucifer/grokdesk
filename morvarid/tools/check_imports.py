#!/usr/bin/env python3
"""Static import scanner for the morvarid Compose sources.

Two passes:
  1. extension pass — a `Modifier.<ext>` used in a file that never imports `<ext>`
  2. symbol pass — a well-known Compose / AndroidX type referenced but never imported

Neither pass replaces the compiler. They exist because the build can only run in CI and each
CI round trip costs minutes; this catches the whole class of "forgot an import" mistakes locally.

Run from the morvarid/ directory:  python3 tools/check_imports.py
"""
import pathlib
import re
import sys

ROOT = pathlib.Path('app/src/main/java')

# Modifier extensions that must be imported before `Modifier.foo` compiles.
MODIFIER_EXT = [
    'background', 'border', 'clip', 'clickable', 'combinedClickable', 'semantics', 'selectable',
    'offset', 'absoluteOffset', 'padding', 'fillMaxSize', 'fillMaxWidth', 'fillMaxHeight',
    'size', 'width', 'height', 'heightIn', 'widthIn', 'requiredHeight', 'alpha', 'graphicsLayer',
    'shadow', 'drawBehind', 'drawWithCache', 'drawWithContent', 'onSizeChanged', 'verticalScroll',
    'horizontalScroll', 'zIndex', 'blur', 'scale', 'rotate', 'testTag',
    'clearAndSetSemantics', 'scrollbar', 'nestedScroll', 'focusable',
]

# Capitalised types that the project uses constantly and that are easy to forget when a block
# is pasted from another screen. Map is name -> module it normally comes from (for the message).
SYMBOLS = {
    'Box': 'androidx.compose.foundation.layout',
    'Row': 'androidx.compose.foundation.layout',
    'Column': 'androidx.compose.foundation.layout',
    'Spacer': 'androidx.compose.foundation.layout',
    'Arrangement': 'androidx.compose.foundation.layout',
    'Alignment': 'androidx.compose.ui',
    'PaddingValues': 'androidx.compose.foundation.layout',
    'BoxWithConstraints': 'androidx.compose.foundation.layout',
    'FlowRow': 'androidx.compose.foundation.layout',
    'Text': 'androidx.compose.material3',
    'Icon': 'androidx.compose.material3',
    'IconButton': 'androidx.compose.material3',
    'Button': 'androidx.compose.material3',
    'OutlinedButton': 'androidx.compose.material3',
    'TextButton': 'androidx.compose.material3',
    'Switch': 'androidx.compose.material3',
    'Slider': 'androidx.compose.material3',
    'Card': 'androidx.compose.material3',
    'ElevatedCard': 'androidx.compose.material3',
    'Surface': 'androidx.compose.material3',
    'MaterialTheme': 'androidx.compose.material3',
    'CircularProgressIndicator': 'androidx.compose.material3',
    'LinearProgressIndicator': 'androidx.compose.material3',
    'OutlinedTextField': 'androidx.compose.material3',
    'AlertDialog': 'androidx.compose.material3',
    'Checkbox': 'androidx.compose.material3',
    'Scaffold': 'androidx.compose.material3',
    'SnackbarHost': 'androidx.compose.material3',
    'SnackbarHostState': 'androidx.compose.material3',
    'Divider': 'androidx.compose.material3',
    'HorizontalDivider': 'androidx.compose.material3',
    'DropdownMenu': 'androidx.compose.material3',
    'DropdownMenuItem': 'androidx.compose.material3',
    'RoundedCornerShape': 'androidx.compose.foundation.shape',
    'CircleShape': 'androidx.compose.foundation.shape',
    'LazyColumn': 'androidx.compose.foundation.lazy',
    'LazyRow': 'androidx.compose.foundation.lazy',
    'itemsIndexed': 'androidx.compose.foundation.lazy',
    'rememberLazyListState': 'androidx.compose.foundation.lazy',
    'Canvas': 'androidx.compose.foundation',
    'BasicText': 'androidx.compose.foundation.text',
    'CoreTextField': 'androidx.compose.foundation.text',
    'KeyboardActions': 'androidx.compose.foundation.text',
    'KeyboardOptions': 'androidx.compose.foundation.text',
    'Path': 'androidx.compose.ui.graphics',
    'Brush': 'androidx.compose.ui.graphics',
    'Color': 'androidx.compose.ui.graphics',
    'Stroke': 'androidx.compose.ui.graphics.drawscope',
    'DrawScope': 'androidx.compose.ui.graphics.drawscope',
    'buildAnnotatedString': 'androidx.compose.ui.text',
    'withStyle': 'androidx.compose.ui.text',
    'SpanStyle': 'androidx.compose.ui.text',
    'TextStyle': 'androidx.compose.ui.text',
    'AnnotatedString': 'androidx.compose.ui.text',
    'FontWeight': 'androidx.compose.ui.text.font',
    'FontFamily': 'androidx.compose.ui.text.font',
    'TextAlign': 'androidx.compose.ui.text.style',
    'TextDecoration': 'androidx.compose.ui.text.style',
    'TextOverflow': 'androidx.compose.ui.text.style',
    'Modifier': 'androidx.compose.ui',
    'Composable': 'androidx.compose.runtime',
    'CompositionLocalProvider': 'androidx.compose.runtime',
    'remember': 'androidx.compose.runtime',
    'mutableStateOf': 'androidx.compose.runtime',
    'mutableFloatStateOf': 'androidx.compose.runtime',
    'mutableIntStateOf': 'androidx.compose.runtime',
    'mutableStateListOf': 'androidx.compose.runtime',
    'derivedStateOf': 'androidx.compose.runtime',
    'staticCompositionLocalOf': 'androidx.compose.runtime',
    'compositionLocalOf': 'androidx.compose.runtime',
    'ProvidedValues': 'androidx.compose.runtime',
    'LaunchedEffect': 'androidx.compose.runtime',
    'DisposableEffect': 'androidx.compose.runtime',
    'SideEffect': 'androidx.compose.runtime',
    'snapshotFlow': 'androidx.compose.runtime',
    'withFrameNanos': 'androidx.compose.runtime',
    'getValue': 'androidx.compose.runtime',
    'setValue': 'androidx.compose.runtime',
    'nonRestartableComposable': 'androidx.compose.runtime',
    'animateFloatAsState': 'androidx.compose.animation.core',
    'animateDpAsState': 'androidx.compose.animation.core',
    'animateColorAsState': 'androidx.compose.animation',
    'AnimatedVisibility': 'androidx.compose.animation',
    'AnimatedContent': 'androidx.compose.animation',
    'fadeIn': 'androidx.compose.animation',
    'fadeOut': 'androidx.compose.animation',
    'expand_in': 'androidx.compose.animation',
    'slideInVertically': 'androidx.compose.animation',
    'slideOutVertically': 'androidx.compose.animation',
    'slideInHorizontally': 'androidx.compose.animation',
    'slideOutHorizontally': 'androidx.compose.animation',
    'updateTransition': 'androidx.compose.animation',
    'rememberInfiniteTransition': 'androidx.compose.animation.core',
    'infiniteRepeatable': 'androidx.compose.animation.core',
    'repeatable': 'androidx.compose.animation.core',
    'Animatable': 'androidx.compose.animation.core',
    'tween': 'androidx.compose.animation.core',
    'spring': 'androidx.compose.animation.core',
    'snap': 'androidx.compose.animation.core',
    'keyframes': 'androidx.compose.animation.core',
    'FastOutSlowInEasing': 'androidx.compose.animation.core',
    'LinearEasing': 'androidx.compose.animation.core',
    'collectAsStateWithLifecycle': 'androidx.lifecycle.compose',
    'collectLatest': 'androidx.lifecycle',
    'LocalContext': 'androidx.compose.ui.platform',
    'LocalDensity': 'androidx.compose.ui.platform',
    'LocalLayoutDirection': 'androidx.compose.ui.platform',
    'LocalConfiguration': 'androidx.compose.ui.platform',
    'LocalClipboardManager': 'androidx.compose.ui.platform',
    'LocalView': 'androidx.compose.ui.platform',
    'LocalSoftwareKeyboardController': 'androidx.compose.ui.platform',
    'ImageVector': 'androidx.compose.ui.graphics.vector',
    'Bitmap': 'android.graphics',
    'Paint': 'android.graphics',
    'Shader': 'android.graphics',
    'RadialGradient': 'android.graphics',
    'LinearGradient': 'android.graphics',
    'BlurMaskFilter': 'android.graphics',
    'PorterDuff': 'android.graphics',
    'PorterDuffXfermode': 'android.graphics',
    'RectF': 'android.graphics',
    'BitmapDrawable': 'android.graphics.drawable',
    'Canvas_android': 'android.graphics',
    'Offset': 'androidx.compose.ui.geometry',
    'Rect': 'androidx.compose.ui.geometry',
    'Size_f': 'androidx.compose.ui.geometry',
    'CornerRadius': 'androidx.compose.ui.geometry',
    'IntOffset': 'androidx.compose.ui.unit',
    'IntSize': 'androidx.compose.ui.unit',
    'Dp': 'androidx.compose.ui.unit',
    'TextStyleX': 'androidx.compose.ui.text',
    'rememberRipple': 'androidx.compose.material.ripple',
}

# Symbols that are referenced as a receiver of a fully qualified member we should not flag.
SKIP_NAMES = {'BitmapDrawable', 'Canvas_android', 'Size_f', 'TextStyleX', 'ProvidedValues',
              'RectF', 'CoreTextField', 'itemsIndexed', 'expand_in', 'LinearEasing',
              'nonRestartableComposable', 'rememberRipple', 'collectLatest', 'Rect'}


def strip_noise(src: str) -> str:
    src = re.sub(r'/\*.*?\*/', ' ', src, flags=re.S)
    src = re.sub(r'//[^\n]*', ' ', src)
    src = re.sub(r'"""[^"]*"""', '""', src, flags=re.S)
    return re.sub(r'"(?:\\.|[^"\\])*"', '""', src)


def referenced(name: str, code: str) -> int:
    """Count references that look like they need an import.

    A name is *not* a reference when it follows a dot (`androidx...Color`), precedes a dot
    (`Color(0xFF..)` is fine but `Bitmap.Config` is qualified), sits in an `import`/`package`
    line, or appears as a declaration/parameter label.
    """
    code = re.sub(r'^(?:import|package)\b[^\n]*', '', code, flags=re.M)
    hits = 0
    for m in re.finditer(r'(?<![A-Za-z0-9_$.])' + re.escape(name) + r'(?![A-Za-z0-9_$])', code):
        after = code[m.end():m.end() + 1]
        if after == '.':
            continue
        hits += 1
    return hits


problems = []
for f in sorted(ROOT.rglob('*.kt')):
    src = f.read_text()
    rel = str(f.relative_to(ROOT.parent.parent.parent))
    imports = set(re.findall(r'^import\s+([\w.]+)', src, re.M))
    imported_tails = {i.rsplit('.', 1)[-1] for i in imports}
    code = strip_noise(src)
    declared = set(re.findall(r'(?:class|interface|object|enum class|data class|fun|val)\s+(\w+)', src))

    for ext in MODIFIER_EXT:
        if not re.search(r'\bModifier\b[^.\n]*\.' + ext + r'\(', code):
            continue
        if ext in imported_tails:
            continue
        owners = sorted(i for i in imports if i.endswith('.' + ext))
        note = ('imported at ' + owners[0]) if owners else 'not imported (look in androidx.compose.ui.draw / .foundation.layout / .graphics)'
        problems.append(f'{rel}: Modifier.{ext} used but {note}')

    for name, module in SYMBOLS.items():
        if name in SKIP_NAMES or name in declared or name in imported_tails:
            continue
        if referenced(name, code) == 0:
            continue
        problems.append(f'{rel}: {name} used but not imported (from {module})')

if problems:
    print('\n'.join(problems))
    print(f'\n{len(problems)} potential problem(s)')
    sys.exit(1)
print('import scan clean')
