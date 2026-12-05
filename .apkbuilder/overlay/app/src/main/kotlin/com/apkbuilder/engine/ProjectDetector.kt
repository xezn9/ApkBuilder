package com.apkbuilder.engine

import org.json.JSONObject
import java.io.InputStream
import java.util.zip.ZipInputStream

/** أنواع المشاريع التي يتعرف عليها التطبيق ويبنيها. */
enum class ProjectType(val label: String) {
    ANDROID("Android (Gradle)"),
    FLUTTER("Flutter"),
    REACT_NATIVE("React Native"),
    EXPO("Expo"),
    CAPACITOR("Capacitor / Ionic"),
    CORDOVA("Cordova"),
    KIVY("Python (Kivy / Buildozer)"),
    DOTNET(".NET / MAUI (أندرويد)"),
    WEB("موقع ويب (يُغلَّف كتطبيق)")
}

/** نتيجة التعرف على المشروع. */
data class ProjectInfo(
    val type: ProjectType,
    /** مسار مجلد المشروع داخل الأرشيف أو المستودع ("" = الجذر). */
    val root: String,
    val jdk: String = "17",
    val node: String = "20",
    /** إصدار Gradle المطلوب تثبيته — فقط عند غياب gradlew أو gradle-wrapper.jar. */
    val gradleVersion: String? = null,
    val pm: String = "npm",
    val hasAndroidDir: Boolean = false,
    val hasBuildScript: Boolean = false,
    val flutterName: String = "app",
    /** Flutter: نسخة محددة يطلبها المشروع (.fvmrc / pubspec / Dart 2.x). null = آخر stable. */
    val flutterVersion: String? = null,
    /** .NET: هدف أندرويد كاملاً مثل net9.0-android، واسم ملف csproj، ورقم إصدار .NET الرئيسي. */
    val framework: String = "",
    val projectFile: String = "",
    val dotnetMajor: String = "",
    val maui: Boolean = false
) {
    val summary: String
        get() = if (root.isEmpty()) type.label else "${type.label} — $root"
}

class UnsupportedProjectException(message: String) : Exception(message)

/**
 * يتعرف على نوع المشروع من قائمة مساراته (سواء من zip أو من المستودع)،
 * ثم يولّد ملف GitHub Actions المناسب له. المستخدم لا يحتاج لكتابة build.yml أبداً.
 */
object ProjectDetector {

    const val WORKFLOW_PATH = ".github/workflows/apkbuilder.yml"
    const val UPLOAD_DIR = "project"

    /** اسم خطوة رفع الـ APK في الـ workflow المولَّد — يعتمد عليه التطبيق لتنزيل الـ APK فور رفعه دون انتظار خطوات الإنهاء. */
    const val UPLOAD_STEP_NAME = "رفع ملف APK"

    // ------------------------------------------------------------------ تنظيف المسارات

    private val JUNK_SEGMENTS = setOf(".git", ".gradle", "node_modules", "__MACOSX", ".idea", ".dart_tool", "Pods", ".github")
    private val SOURCE_SEGMENTS = setOf("src", "lib", "java", "kotlin", "sources", "include")

    /** ملفات ناتجة عن البناء أو لا قيمة لها — لا تُرفع ولا تُحلَّل. */
    fun isJunk(path: String): Boolean {
        val segs = path.split('/')
        for ((i, s) in segs.withIndex()) {
            if (s in JUNK_SEGMENTS) return true
            // مجلد build الناتج عن Gradle/Flutter (وليس حزمة برمجية اسمها build داخل src)
            if (s == "build" && i < segs.size - 1 && segs.take(i).none { it in SOURCE_SEGMENTS }) return true
        }
        val name = segs.last()
        return name == ".DS_Store" || name == "local.properties" ||
            name.endsWith(".apk", true) || name.endsWith(".aab", true)
    }

    /** يقرأ zip إلى خريطة (مسار ← بايتات) ويزيل المجلد الجذري الوحيد إن وُجد. */
    fun readZip(input: InputStream): Map<String, ByteArray> {
        val raw = LinkedHashMap<String, ByteArray>()
        ZipInputStream(input.buffered()).use { z ->
            var e = z.nextEntry
            while (e != null) {
                val name = e.name.replace('\\', '/').trimStart('/')
                if (!e.isDirectory && name.isNotEmpty() && !name.split('/').contains("..") && !isJunk(name)) {
                    raw[name] = z.readBytes()
                }
                e = z.nextEntry
            }
        }
        if (raw.isEmpty()) return raw
        val single = raw.keys.map { it.substringBefore('/') }.toSet().size == 1
        return if (single && raw.keys.all { it.contains('/') }) raw.mapKeys { it.key.substringAfter('/') } else raw
    }

    // ------------------------------------------------------------------ التعرف

    /**
     * يحدد نسخة Flutter التي يطلبها المشروع (وإلا يُستعمل آخر stable):
     *  1) .fvmrc أو .fvm/fvm_config.json  2) environment: flutter: 3.x.y (نسخة مطابقة بلا مدى)
     *  3) مشروع قديم يحدّ Dart بـ <3.0.0 → آخر Flutter يحمل Dart 2 وهو 3.7.12
     */
    private fun flutterVersionOf(d: String, pubspec: String, read: (String) -> String?): String? {
        val fvm = Regex("\"(?:flutter|flutterSdkVersion)\"\\s*:\\s*\"([0-9]+\\.[0-9]+\\.[0-9]+)\"")
        for (f in listOf(".fvmrc", ".fvm/fvm_config.json")) {
            read(join(d, f))?.let { t -> fvm.find(t)?.let { return it.groupValues[1] } }
        }
        Regex("(?m)^\\s+flutter:\\s*[\"']?([0-9]+\\.[0-9]+\\.[0-9]+)[\"']?\\s*(?:#.*)?$").find(pubspec)
            ?.let { return it.groupValues[1] }
        val dart = Regex("(?m)^\\s+sdk:\\s*[\"']?([^\"'\\n#]+?)[\"']?\\s*(?:#.*)?$").findAll(pubspec)
            .map { it.groupValues[1].trim() }
            .firstOrNull { it != "flutter" && it.any(Char::isDigit) }
        if (dart != null) {
            val upperBelow3 = Regex("<\\s*3\\.0\\.0").containsMatchIn(dart) || Regex("^\\^\\s*2\\.").containsMatchIn(dart)
            val low = Regex("(?:>=|\\^)\\s*([0-9]+)\\.([0-9]+)").find(dart)
            val lowOk = low == null || low.groupValues[1].toInt() < 2 ||
                (low.groupValues[1].toInt() == 2 && low.groupValues[2].toInt() <= 19)
            if (upperBelow3 && lowOk) return "3.7.12"
        }
        return null
    }

    private fun depth(d: String) = if (d.isEmpty()) 0 else d.count { it == '/' } + 1
    private fun join(a: String, b: String) = if (a.isEmpty()) b else "$a/$b"

    /**
     * @param read يقرأ محتوى ملف نصي (أو null إن لم يوجد) — يُستدعى للملفات الصغيرة فقط.
     * @return null إن لم يُعرف النوع، ويرمي [UnsupportedProjectException] للأنواع المعروفة غير المدعومة.
     */
    fun detect(allPaths: Collection<String>, read: (String) -> String?): ProjectInfo? {
        val paths = allPaths.filter { !isJunk(it) }
        val set = paths.toHashSet()

        fun has(dir: String, name: String) = join(dir, name) in set
        fun hasDir(dir: String, name: String): Boolean {
            val p = join(dir, name) + "/"
            return paths.any { it.startsWith(p) }
        }
        fun dirsOf(vararg names: String): List<String> =
            paths.filter { p -> names.any { n -> p == n || p.endsWith("/$n") } }
                .map { it.substringBeforeLast('/', "") }
                .distinct()
                .filter { depth(it) <= 3 }
                .sortedBy { depth(it) }

        fun pmOf(d: String) = when {
            has(d, "pnpm-lock.yaml") -> "pnpm"
            has(d, "yarn.lock") -> "yarn"
            else -> "npm"
        }

        // 1) Flutter
        for (d in dirsOf("pubspec.yaml")) {
            val txt = read(join(d, "pubspec.yaml")) ?: continue
            if (!Regex("sdk:\\s*flutter").containsMatchIn(txt)) continue
            val name = Regex("(?m)^name:\\s*([A-Za-z0-9_]+)").find(txt)?.groupValues?.get(1) ?: "app"
            // مجلد android يُعتبر موجوداً فقط إن كان فيه AndroidManifest (وإلا نُنشئه بـ flutter create)
            val androidPrefix = join(d, "android") + "/"
            val hasAndroid = paths.any { it.startsWith(androidPrefix) && it.endsWith("AndroidManifest.xml") }
            val fver = flutterVersionOf(d, txt, read)
            val gradleOld = read(join(d, "android/gradle/wrapper/gradle-wrapper.properties"))?.let {
                Regex("gradle-([0-9]+)\\.([0-9]+)").find(it)?.let { m ->
                    val a = m.groupValues[1].toInt(); val b = m.groupValues[2].toInt()
                    a < 7 || (a == 7 && b < 3)
                }
            } == true
            return ProjectInfo(
                ProjectType.FLUTTER, d, jdk = if (gradleOld) "11" else "17",
                hasAndroidDir = hasAndroid, flutterName = name.lowercase(), flutterVersion = fver
            )
        }

        // 2) Kivy / Buildozer
        dirsOf("buildozer.spec").firstOrNull()?.let { return ProjectInfo(ProjectType.KIVY, it) }

        // 3) Capacitor / Ionic
        dirsOf("capacitor.config.ts", "capacitor.config.js", "capacitor.config.json").firstOrNull()?.let { d ->
            val txt = read(join(d, "package.json")).orEmpty()
            val major = Regex("\"@capacitor/(?:core|android)\"\\s*:\\s*\"[^0-9\"]*([0-9]+)").find(txt)
                ?.groupValues?.get(1)?.toIntOrNull() ?: 7
            return ProjectInfo(
                ProjectType.CAPACITOR, d,
                jdk = if (major >= 7) "21" else "17",
                // Capacitor 9+ يشترط Node 24، و7/8 يكفيهما 22
                node = when { major >= 9 -> "24"; major >= 7 -> "22"; else -> "20" },
                pm = pmOf(d), hasAndroidDir = hasDir(d, "android")
            )
        }

        // 4) React Native / Expo — وفي نفس الحلقة نلتقط مشاريع الويب العاملة بـ npm
        var webNodeDir: String? = null
        for (d in dirsOf("package.json")) {
            val txt = read(join(d, "package.json")) ?: continue
            val pj = try { JSONObject(txt) } catch (_: Exception) { continue }
            val deps = HashSet<String>()
            for (k in listOf("dependencies", "devDependencies")) {
                pj.optJSONObject(k)?.keys()?.forEach { deps.add(it) }
            }
            val type = when {
                "expo" in deps -> ProjectType.EXPO
                "react-native" in deps -> ProjectType.REACT_NATIVE
                else -> null
            }
            if (type != null) {
                // React Native الحديث يحتاج Node 22؛ الإصدارات حتى 0.72 (Expo ≤ 49) نبقيها على 18
                val rnVer = listOf("dependencies", "devDependencies")
                    .firstNotNullOfOrNull { k -> pj.optJSONObject(k)?.optString("react-native", "")?.takeIf { it.isNotEmpty() } }
                val rnMinor = Regex("0\\.([0-9]+)").find(rnVer.orEmpty())?.groupValues?.get(1)?.toIntOrNull()
                return ProjectInfo(
                    type, d, node = if (rnMinor != null && rnMinor <= 72) "18" else "22",
                    pm = pmOf(d), hasAndroidDir = hasDir(d, "android")
                )
            }
            if (webNodeDir == null && pj.optJSONObject("scripts")?.has("build") == true &&
                !deps.contains("cordova-android")
            ) webNodeDir = d
        }

        // 5) Cordova
        for (d in dirsOf("config.xml")) {
            if (read(join(d, "config.xml"))?.contains("<widget") == true) {
                return ProjectInfo(ProjectType.CORDOVA, d, node = "22", hasAndroidDir = hasDir(d, "platforms/android"))
            }
        }

        // 6) Android Gradle عادي (Kotlin / Java)
        for (d in dirsOf("settings.gradle", "settings.gradle.kts", "build.gradle", "build.gradle.kts")) {
            val p = if (d.isEmpty()) "" else "$d/"
            if (paths.none { it.startsWith(p) && it.endsWith("AndroidManifest.xml") }) continue

            val text = listOf(
                "build.gradle", "build.gradle.kts", "settings.gradle", "settings.gradle.kts", "gradle/libs.versions.toml"
            ).mapNotNull { read(join(d, it)) }.joinToString("\n")
            val agp = listOf(
                Regex("com\\.android\\.(?:application|library)[\"')\\s]+version\\s*\\(?\\s*[\"']([0-9]+)\\.([0-9]+)"),
                Regex("com\\.android\\.tools\\.build:gradle:([0-9]+)\\.([0-9]+)"),
                Regex("(?m)^\\s*(?:agp|androidGradlePlugin|android-gradle-plugin|androidGradle)\\s*=\\s*\"([0-9]+)\\.([0-9]+)")
            ).firstNotNullOfOrNull { it.find(text) }
                ?.let { it.groupValues[1].toInt() to it.groupValues[2].toInt() }

            val jdk = if (agp != null && (agp.first < 7 || (agp.first == 7 && agp.second < 3))) "11" else "17"
            val hasWrapper = has(d, "gradlew") && has(d, "gradle/wrapper/gradle-wrapper.jar")
            val wrapperVer = read(join(d, "gradle/wrapper/gradle-wrapper.properties"))?.let {
                Regex("gradle-([0-9][0-9A-Za-z.\\-]*?)-(?:bin|all)\\.zip").find(it)?.groupValues?.get(1)
            }
            val gradleVer = wrapperVer ?: when {
                agp == null -> "8.14.3"
                agp.first >= 9 -> "current"
                agp.first == 8 -> "8.14.3"
                agp.first == 7 -> "7.6.4"
                else -> "6.9.4"
            }
            return ProjectInfo(ProjectType.ANDROID, d, jdk = jdk, gradleVersion = if (hasWrapper) null else gradleVer)
        }

        // 6b) .NET لأندرويد / MAUI — قبل الويب لأن Blazor Hybrid فيه wwwroot/index.html
        for (f in paths.filter { it.endsWith(".csproj", true) && depth(it.substringBeforeLast('/', "")) <= 3 }
            .sortedBy { depth(it.substringBeforeLast('/', "")) }) {
            val txt = read(f) ?: continue
            val m = Regex("net([0-9]+)\\.0-android[0-9.]*").find(txt) ?: continue
            return ProjectInfo(
                ProjectType.DOTNET, f.substringBeforeLast('/', ""), jdk = "17",
                framework = m.value, projectFile = f.substringAfterLast('/'),
                dotnetMajor = m.groupValues[1], maui = txt.contains("UseMaui", ignoreCase = true)
            )
        }

        // 7) موقع ويب: مشروع npm له سكربت build، أو index.html بسيط
        webNodeDir?.let { return ProjectInfo(ProjectType.WEB, it, jdk = "21", node = "24", pm = pmOf(it), hasBuildScript = true) }
        dirsOf("index.html").firstOrNull { depth(it) <= 1 }?.let {
            return ProjectInfo(ProjectType.WEB, it, jdk = "21", node = "24")
        }

        // أنواع معروفة لكن غير مدعومة
        if (has("", "ProjectSettings/ProjectVersion.txt") || dirsOf("ProjectVersion.txt").isNotEmpty())
            throw UnsupportedProjectException("مشروع Unity يحتاج تفعيل ترخيص Unity ولا يمكن بناؤه تلقائياً على GitHub Actions. إن كان عندك سكربت بناء جاهز فاستورد ملف build.yml مخصصاً.")
        if (dirsOf("project.godot").isNotEmpty())
            throw UnsupportedProjectException("مشاريع Godot غير مدعومة حالياً (تحتاج قوالب التصدير وإعداد توقيع).")
        if (paths.any { it.endsWith(".csproj") })
            throw UnsupportedProjectException("مشروع .NET هذا لا يستهدف أندرويد (لم أجد net*-android في ملف csproj). مشاريع Xamarin القديمة غير مدعومة.")
        return null
    }

    // ------------------------------------------------------------------ توليد الـ workflow

    private fun q(s: String) = "'" + s.replace("'", "''") + "'"

    /**
     * يعيد بناء مجلد المشروع من `.apkbuilder/`: يجمع أجزاء الـ zip الأساسي ويفكها، ثم ينسخ فوقها
     * ملفات overlay (المتغيرة بعد الأساس)، ثم يحذف الملفات المذكورة في deleted.txt.
     * نستخدم python بدل unzip لأنه يقرأ أسماء الملفات العربية/UTF-8 بشكل صحيح.
     */
    private fun restoreScript(dest: String): String = """
python3 - <<'PY'
import glob, io, os, shutil, zipfile

S = '.apkbuilder'
DEST = '$dest'
parts = sorted(glob.glob(S + '/base/part-*'))
if not parts:
    raise SystemExit('لم أجد أجزاء المشروع في .apkbuilder/base')
blob = io.BytesIO()
for p in parts:
    with open(p, 'rb') as f:
        blob.write(f.read())
shutil.rmtree(DEST, ignore_errors=True)
os.makedirs(DEST)
with zipfile.ZipFile(blob) as z:
    z.extractall(DEST)
base_files = sum(len(fs) for _, _, fs in os.walk(DEST))

ov = S + '/overlay'
changed = 0
if os.path.isdir(ov):
    for root, _, names in os.walk(ov):
        for n in names:
            src = os.path.join(root, n)
            out = os.path.join(DEST, os.path.relpath(src, ov))
            os.makedirs(os.path.dirname(out), exist_ok=True)
            shutil.copyfile(src, out)
            changed += 1

removed = 0
dl = S + '/state/deleted.txt'
if os.path.isfile(dl):
    with open(dl, encoding='utf-8') as f:
        for line in f.read().split('\n'):
            rel = line.rstrip('\r')
            if rel and '..' not in rel.split('/'):
                target = os.path.join(DEST, rel)
                if os.path.isfile(target):
                    os.remove(target)
                    removed += 1

for root, _, names in os.walk(DEST):
    for n in names:
        if n == 'gradlew' or n.endswith('.sh'):
            os.chmod(os.path.join(root, n), 0o755)
print('تم فك المشروع: %d ملف أساسي + %d معدّل - %d محذوف' % (base_files, changed, removed))
PY
""".trim()

    // ------------------------------------------------------------ ملف build.yml مخصص من المستخدم

    /** علامة يضعها المستخدم داخل ملفه (تعليق) ليمنع التطبيق من إضافة خطوة فك الضغط تلقائياً. */
    const val NO_INJECT_MARK = "apkbuilder:no-inject"

    /** نتيجة فحص ملف بناء من المستخدم: [error] يمنع استخدامه، و[warnings] مجرد تنبيهات. */
    data class WorkflowCheck(val error: String?, val warnings: List<String>)

    fun checkCustomWorkflow(text: String): WorkflowCheck {
        val t = text.removePrefix("\uFEFF")
        if (t.isBlank()) return WorkflowCheck("الملف فارغ", emptyList())
        if (t.contains('\u0000')) return WorkflowCheck("هذا ليس ملف نصياً صالحاً", emptyList())
        val body = t.lines().filter { !it.trimStart().startsWith("#") }.joinToString("\n")
        if (!Regex("(?m)^jobs\\s*:").containsMatchIn(body))
            return WorkflowCheck("الملف لا يحتوي jobs: — ليس ملف GitHub Actions صالحاً", emptyList())
        if (!body.contains("workflow_dispatch"))
            return WorkflowCheck("أضف workflow_dispatch: تحت on: حتى يستطيع التطبيق تشغيل البناء", emptyList())
        val w = ArrayList<String>()
        if (!body.contains("upload-artifact"))
            w.add("الملف لا يحتوي actions/upload-artifact — لن يستطيع التطبيق تنزيل الـ APK")
        return WorkflowCheck(null, w)
    }

    /**
     * يجهّز ملف المستخدم للرفع كما هو، مع إضافة خطوة «فك ضغط المشروع» تلقائياً بعد actions/checkout
     * عندما يُرفع المشروع كأجزاء zip (فيصير المشروع جاهزاً داخل مجلد [prefix] قبل خطواته).
     * لا يُضاف شيء إن احتوى ملفه على [NO_INJECT_MARK] أو على إشارة لـ `.apkbuilder/base` (أي أنه يفك بنفسه).
     */
    fun customWorkflow(text: String, prefix: String, restoreFromZip: Boolean): String {
        val src = text.removePrefix("\uFEFF").replace("\r\n", "\n")
        if (!restoreFromZip || src.contains(NO_INJECT_MARK) || src.contains(".apkbuilder/base")) return src

        val lines = src.split('\n').toMutableList()
        fun indentOf(s: String) = s.length - s.trimStart().length
        fun skippable(s: String) = s.isBlank() || s.trimStart().startsWith("#")

        fun restoreStep(ind: Int): List<String> {
            val pad = " ".repeat(ind)
            return buildList {
                add("$pad- name: ${q("فك ضغط المشروع (ApkBuilder)")}")
                add("$pad  run: |")
                restoreScript(prefix).lines().forEach { add("$pad    $it") }
            }
        }
        fun checkoutStep(ind: Int): List<String> {
            val pad = " ".repeat(ind)
            return listOf("$pad- name: ${q("تنزيل الكود")}", "$pad  uses: actions/checkout@v4")
        }

        // 1) بعد كل خطوة checkout موجودة
        val inserts = sortedMapOf<Int, List<String>>()
        for (i in lines.indices) {
            if (skippable(lines[i]) || !lines[i].contains("actions/checkout")) continue
            var j = i
            while (j >= 0 && !lines[j].trimStart().startsWith("- ")) j--
            if (j < 0) continue
            val stepIndent = indentOf(lines[j])
            var k = i + 1
            while (k < lines.size && (skippable(lines[k]) || indentOf(lines[k]) > stepIndent)) k++
            inserts[k] = restoreStep(stepIndent)
        }
        // 2) لا يوجد checkout: نضيف checkout + فك الضغط في أول steps:
        if (inserts.isEmpty()) {
            val m = lines.indexOfFirst { Regex("^\\s*steps:\\s*$").matches(it) }
            if (m < 0) return src
            var k = m + 1
            while (k < lines.size && skippable(lines[k])) k++
            if (k >= lines.size) return src
            inserts[k] = checkoutStep(indentOf(lines[k])) + restoreStep(indentOf(lines[k]))
        }
        for ((idx, block) in inserts.entries.reversed()) lines.addAll(idx, block)
        return lines.joinToString("\n")
    }

    private fun gradleCmd(task: String) =
        "if [ -f gradlew ] && [ -f gradle/wrapper/gradle-wrapper.jar ]; then\n" +
            "  chmod +x gradlew\n" +
            "  ./gradlew $task --stacktrace\n" +
            "else\n" +
            "  gradle $task --stacktrace\n" +
            "fi"

    /**
     * سكربت Gradle (init script) يُفعَّل في وضع Release فقط — بدون تعديل ملفات المشروع:
     *  - يشغّل R8 لتصغير الكود (minify) وتصغير الموارد (shrinkResources) → يقلّل حجم الـ APK
     *  - يوقّع نسخة release بنفس توقيع نسخة debug الخاصة بالمشروع (نفس المفتاح) فتتثبت كتحديث فوق القديمة
     *  - يعطّل lintVital حتى لا يفشل البناء بسبب تحذيرات الـ lint
     * يُكتب في مجلد init.d الخاص بـ Gradle فيشمل gradlew و gradle وCordova وغيرها.
     */
    private val RELEASE_INIT = """
allprojects { p ->
    p.tasks.configureEach { t ->
        if (t.name.startsWith('lintVital')) { t.enabled = false }
    }
    p.afterEvaluate {
        def android = p.extensions.findByName('android')
        if (android != null && p.plugins.hasPlugin('com.android.application')) {
            def rel = android.buildTypes.findByName('release')
            if (rel != null) {
                rel.minifyEnabled = true
                rel.shrinkResources = true
                rel.proguardFiles(android.getDefaultProguardFile('proguard-android-optimize.txt'))
                def dbg = android.buildTypes.findByName('debug')
                rel.signingConfig = (dbg != null && dbg.signingConfig != null) ? dbg.signingConfig : android.signingConfigs.getByName('debug')
            }
        }
    }
}
""".trim()

    /**
     * Flutter في Release: لا نغيّر التصغير (Flutter يتولاه بنفسه) — فقط نجبر التوقيع على مفتاح debug
     * حتى لا يفشل البناء بسبب key.properties / keystore غير موجود، ونعطّل lintVital.
     */
    private val FLUTTER_RELEASE_INIT = """
allprojects { p ->
    p.tasks.configureEach { t ->
        if (t.name.startsWith('lintVital')) { t.enabled = false }
    }
    p.afterEvaluate {
        def android = p.extensions.findByName('android')
        if (android != null && p.plugins.hasPlugin('com.android.application')) {
            def rel = android.buildTypes.findByName('release')
            if (rel != null) {
                rel.signingConfig = android.signingConfigs.getByName('debug')
            }
        }
    }
}
""".trim()

    /** خطوة تجهيز وضع Release: تكتب سكربت التصغير والتوقيع في مجلد init.d. */
    private fun releaseSetupScript(init: String = RELEASE_INIT): String = listOf(
        "D=\"\${GRADLE_USER_HOME:-\$HOME/.gradle}/init.d\"",
        "mkdir -p \"\$D\"",
        "cat > \"\$D/apkbuilder-release.gradle\" <<'GRADLE_INIT'",
        init,
        "GRADLE_INIT"
    ).joinToString("\n")

    /**
     * يُنفَّذ على جهاز GitHub فقط (لا يلمس ملفات مشروعك ولا المستودع) قبل بناء مشاريع Android Gradle:
     *  - يرفع ذاكرة Gradle إلى 3GB إن كانت غير محددة أو أقل من 2GB (الافتراضي 512MB يسبّب بطئاً شديداً بالتجميع وR8)
     *  - يفعّل البناء المتوازي ويوقف مراقبة الملفات (لا فائدة منها على جهاز مؤقت)
     *  - لا يغيّر أي قيمة حدّدها مشروعك بنفسه، وأي خطأ في الخطوة يتجاهله البناء ولا يفشل.
     */
    private val GRADLE_SPEED_SCRIPT = """
python3 - <<'PY' || true
import os, re
try:
    home = os.environ.get('GRADLE_USER_HOME') or os.path.join(os.path.expanduser('~'), '.gradle')
    os.makedirs(home, exist_ok=True)
    props, multi = {}, set()
    try:
        with open('gradle.properties', encoding='utf-8', errors='replace') as f:
            raw = f.read()
    except OSError:
        raw = ''
    for ln in raw.splitlines():
        t = ln.strip()
        if not t or t[0] in '#!':
            continue
        m = re.match(r'^([A-Za-z0-9_.\-]+)\s*[=:]\s*(.*)${'$'}', t)
        if m:
            props[m.group(1)] = m.group(2)
            if m.group(2).endswith('\\'):
                multi.add(m.group(1))
    add = []
    for k, v in (('org.gradle.parallel', 'true'), ('org.gradle.vfs.watch', 'false')):
        if k not in props:
            add.append(k + '=' + v)
    key = 'org.gradle.jvmargs'
    if key not in multi:
        cur = props.get(key)
        if cur is None:
            add.append(key + '=-Xmx3g -Dfile.encoding=UTF-8')
        else:
            m = re.search(r'-Xmx(\d+)([kKmMgG]?)', cur)
            if m:
                mult = {'k': 1 / 1024, 'm': 1, 'g': 1024, '': 1 / 1048576}[m.group(2).lower()]
                if int(m.group(1)) * mult < 2048:
                    add.append(key + '=' + cur[:m.start()] + '-Xmx3g' + cur[m.end():])
            else:
                add.append(key + '=' + cur + ' -Xmx3g')
    if add:
        with open(os.path.join(home, 'gradle.properties'), 'a', encoding='utf-8') as f:
            f.write('\n# apkbuilder speed\n' + '\n'.join(add) + '\n')
    print('تسريع Gradle:', '; '.join(add) if add else 'لا تغيير (إعدادات المشروع كافية)')
except Exception as e:
    print('تخطي تسريع Gradle:', e)
PY
""".trim()

    private fun installCmd(pm: String) = when (pm) {
        "yarn" -> "yarn install"
        "pnpm" -> "corepack enable\npnpm install"
        else -> "npm install --legacy-peer-deps --no-audit --no-fund"
    }

    /**
     * @param prefix المجلد الذي رُفع فيه المشروع في المستودع ("" إن كان المشروع أصلاً في جذر المستودع).
     * @param appName اسم التطبيق (يُستخدم لمشاريع الويب فقط).
     * @param restoreFromZip true = المشروع مرفوع كأجزاء zip (+ overlay) في `.apkbuilder/` فيُفك داخل [prefix] قبل البناء.
     * @param release true = بناء Release (تصغير R8 + shrinkResources + توقيع debug) لتقليل حجم الـ APK، false = Debug.
     */
    fun workflow(
        info: ProjectInfo, prefix: String, appName: String,
        restoreFromZip: Boolean = false, release: Boolean = false
    ): String {
        val dir = join(prefix, info.root)
        val sb = StringBuilder()

        fun step(
            name: String,
            uses: String? = null,
            params: List<Pair<String, String>> = emptyList(),
            workDir: String? = null,
            run: String? = null
        ) {
            sb.appendLine("      - name: ${q(name)}")
            if (uses != null) sb.appendLine("        uses: $uses")
            if (!workDir.isNullOrEmpty()) sb.appendLine("        working-directory: ${q(workDir)}")
            if (params.isNotEmpty()) {
                sb.appendLine("        with:")
                params.forEach { (k, v) -> sb.appendLine("          $k: ${q(v)}") }
            }
            if (run != null) {
                sb.appendLine("        run: |")
                run.lines().forEach { sb.appendLine("          $it") }
            }
        }

        fun javaStep() = step("إعداد Java ${info.jdk}", "actions/setup-java@v4",
            listOf("distribution" to "temurin", "java-version" to info.jdk))
        // نكتب تراخيص الـ SDK يدوياً بدل android-actions/setup-android (كان يفشل بـ sdkmanager exit code 1)
        fun sdkStep() = step("تجهيز Android SDK", run = listOf(
            "SDK=\"\${ANDROID_HOME:-\${ANDROID_SDK_ROOT:-/usr/local/lib/android/sdk}}\"",
            "LIC='\\n24333f8a63b6825ea9c5514f83c2829b004d1fee\\n8933bad161af4178b1185d1a37fbf41ea5269c55\\nd56f5187479451eabf01fb78af6dfcb131a6481e\\n'",
            "sudo mkdir -p \"\$SDK/licenses\"",
            "printf \"\$LIC\" | sudo tee -a \"\$SDK/licenses/android-sdk-license\" > /dev/null",
            "echo \"ANDROID_HOME=\$SDK\" >> \"\$GITHUB_ENV\"",
            "echo \"ANDROID_SDK_ROOT=\$SDK\" >> \"\$GITHUB_ENV\""
        ).joinToString("\n"))
        fun releaseStep() { if (release) step("تجهيز وضع Release (تصغير الحجم)", run = releaseSetupScript()) }
        val task = if (release) "assembleRelease" else "assembleDebug"
        fun nodeStep() = step("إعداد Node ${info.node}", "actions/setup-node@v4", listOf("node-version" to info.node))
        fun uploadStep(path: String) = step(UPLOAD_STEP_NAME, "actions/upload-artifact@v4",
            listOf("name" to "apk", "path" to path, "if-no-files-found" to "error", "compression-level" to "0", "retention-days" to "1"))

        sb.appendLine("# ملف مُولَّد تلقائياً بواسطة ApkBuilder (${info.type.label}) — يُستبدل عند كل بناء، لا تعدّله يدوياً.")
        sb.appendLine("name: ApkBuilder")
        sb.appendLine("on:")
        sb.appendLine("  workflow_dispatch:")
        sb.appendLine("jobs:")
        sb.appendLine("  build:")
        sb.appendLine("    runs-on: ubuntu-latest")
        sb.appendLine("    timeout-minutes: 60")
        sb.appendLine("    steps:")
        step("تنزيل الكود", "actions/checkout@v4")
        if (restoreFromZip) step("فك ضغط المشروع", run = restoreScript(prefix))

        when (info.type) {
            ProjectType.ANDROID -> {
                javaStep(); sdkStep()
                step("إعداد Gradle", "gradle/actions/setup-gradle@v4",
                    info.gradleVersion?.let { listOf("gradle-version" to it) } ?: emptyList())
                step("تسريع Gradle", workDir = dir, run = GRADLE_SPEED_SCRIPT)
                releaseStep()
                step(if (release) "بناء APK (Release)" else "بناء APK (Debug)", workDir = dir, run = gradleCmd(task))
                uploadStep(join(dir, "**/build/outputs/apk/**/*.apk"))
            }

            ProjectType.FLUTTER -> {
                javaStep(); sdkStep()
                step("إعداد Flutter", "subosito/flutter-action@v2", buildList {
                    add("channel" to "stable")
                    info.flutterVersion?.let { add("flutter-version" to it) }
                    add("cache" to "true")
                })
                if (!info.hasAndroidDir) {
                    step("إنشاء منصة أندرويد", workDir = dir,
                        run = "flutter create --platforms=android --project-name ${info.flutterName} .")
                }
                step("تنزيل الحزم", workDir = dir, run = "flutter pub get")
                if (release) step("تجهيز توقيع Release", run = releaseSetupScript(FLUTTER_RELEASE_INIT))
                // --no-tree-shake-icons: يمنع فشل release الشهير عند استعمال IconData ديناميكي
                step(if (release) "بناء APK (Release)" else "بناء APK (Debug)", workDir = dir,
                    run = if (release) "flutter build apk --release --no-tree-shake-icons" else "flutter build apk --debug")
                uploadStep(join(dir, "build/app/outputs/flutter-apk/*.apk"))
            }

            ProjectType.REACT_NATIVE, ProjectType.EXPO -> {
                javaStep(); sdkStep(); nodeStep()
                step("تثبيت الحزم", workDir = dir, run = installCmd(info.pm))
                if (!info.hasAndroidDir) {
                    step("توليد مجلد android (Expo)", workDir = dir, run = "npx expo prebuild --platform android --no-install")
                }
                releaseStep()   // يبقى assembleRelease دائماً: نسخة debug من React Native تحتاج Metro ولا تعمل مستقلة
                step("بناء APK", workDir = join(dir, "android"), run = gradleCmd("assembleRelease"))
                uploadStep(join(dir, "android/app/build/outputs/apk/**/*.apk"))
            }

            ProjectType.CAPACITOR -> {
                javaStep(); sdkStep(); nodeStep()
                step("تثبيت الحزم", workDir = dir, run = installCmd(info.pm))
                step("بناء الواجهة", workDir = dir, run = "npm run build --if-present")
                if (!info.hasAndroidDir) step("إضافة منصة أندرويد", workDir = dir, run = "npx cap add android")
                step("مزامنة Capacitor", workDir = dir, run = "npx cap sync android")
                releaseStep()
                step(if (release) "بناء APK (Release)" else "بناء APK (Debug)", workDir = join(dir, "android"), run = gradleCmd(task))
                uploadStep(join(dir, "android/app/build/outputs/apk/**/*.apk"))
            }

            ProjectType.CORDOVA -> {
                javaStep(); sdkStep(); nodeStep()
                step("تثبيت Cordova", run = "npm install -g cordova")
                step("تثبيت الحزم", workDir = dir, run = "if [ -f package.json ]; then npm install --legacy-peer-deps --no-audit --no-fund; fi")
                if (!info.hasAndroidDir) step("إضافة منصة أندرويد", workDir = dir, run = "cordova platform add android")
                releaseStep()
                step(if (release) "بناء APK (Release)" else "بناء APK (Debug)", workDir = dir,
                    run = if (release) "cordova build android --release" else "cordova build android")
                uploadStep(join(dir, "platforms/android/app/build/outputs/apk/**/*.apk"))
            }

            ProjectType.KIVY -> {
                step("بناء APK (Buildozer)", "ArtemSBulgakov/buildozer-action@v1",
                    listOf("workdir" to dir.ifEmpty { "." }, "buildozer_version" to "stable"))
                uploadStep(join(dir, "bin/*.apk"))
            }

            ProjectType.DOTNET -> {
                javaStep()
                step("إعداد .NET ${info.dotnetMajor}", "actions/setup-dotnet@v4", listOf("dotnet-version" to "${info.dotnetMajor}.0.x"))
                step("تثبيت workload أندرويد", run = "dotnet workload install ${if (info.maui) "maui-android" else "android"}")
                val proj = info.projectFile
                val fw = info.framework
                val cmd = if (release) listOf(
                    "KS=\"\$RUNNER_TEMP/apkbuilder.keystore\"",
                    "keytool -genkeypair -keystore \"\$KS\" -alias apkbuilder -keyalg RSA -keysize 2048 -validity 10000 -storepass android -keypass android -dname \"CN=ApkBuilder\"",
                    "dotnet publish \"$proj\" -f $fw -c Release -p:AndroidPackageFormat=apk -p:AndroidKeyStore=true -p:AndroidSigningKeyStore=\"\$KS\" -p:AndroidSigningKeyAlias=apkbuilder -p:AndroidSigningKeyPass=android -p:AndroidSigningStorePass=android"
                ).joinToString("\n")
                else "dotnet build \"$proj\" -f $fw -c Debug -p:EmbedAssembliesIntoApk=true"
                step(if (release) "بناء APK (Release)" else "بناء APK (Debug)", workDir = dir, run = cmd)
                uploadStep(join(dir, "**/bin/**/*-Signed.apk"))
            }

            ProjectType.WEB -> {
                javaStep(); sdkStep(); nodeStep()
                val safe = appName.replace(Regex("[^A-Za-z0-9 _-]"), "").trim().ifEmpty { "WebApp" }
                val script = buildString {
                    appendLine("set -e")
                    appendLine("SRC=\"\$PWD\"")
                    if (info.hasBuildScript) {
                        appendLine(installCmd(info.pm))
                        appendLine("npm run build")
                        appendLine("OUT=\"\"")
                        appendLine("for d in dist build out public www; do")
                        appendLine("  if [ -f \"\$d/index.html\" ]; then OUT=\"\$d\"; break; fi")
                        appendLine("done")
                        appendLine("[ -n \"\$OUT\" ] || { echo \"لم أجد index.html في مجلد الإخراج بعد البناء\"; exit 1; }")
                        appendLine("WEB=\"\$SRC/\$OUT\"")
                    } else {
                        appendLine("WEB=\"\$SRC\"")
                    }
                    appendLine("APP=\"\$RUNNER_TEMP/webapp\"")
                    appendLine("mkdir -p \"\$APP/www\"")
                    appendLine("cp -r \"\$WEB\"/. \"\$APP/www/\"")
                    appendLine("rm -rf \"\$APP/www/.git\" \"\$APP/www/node_modules\"")
                    appendLine("cd \"\$APP\"")
                    appendLine("npm init -y")
                    appendLine("npm install @capacitor/core @capacitor/cli @capacitor/android")
                    appendLine("npx cap init '$safe' com.apkbuilder.webapp --web-dir www")
                    appendLine("npx cap add android")
                    appendLine("npx cap sync android")
                    appendLine("cd android")
                    appendLine("chmod +x gradlew")
                    append("./gradlew $task --stacktrace")
                }
                releaseStep()
                step(if (release) "تغليف الموقع وبناء APK (Release)" else "تغليف الموقع وبناء APK (Debug)", workDir = dir, run = script)
                uploadStep("\${{ runner.temp }}/webapp/android/app/build/outputs/apk/**/*.apk")
            }
        }
        return sb.toString()
    }
}
