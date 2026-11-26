package com.example.data.repository

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.example.data.model.ProjectFileItem
import com.example.data.model.ProjectFileType
import com.example.data.model.ProjectTemplate
import java.io.File
import java.util.zip.ZipInputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class ProjectFileStorage(private val context: Context) {

    fun projectDir(projectId: String): File {
        val dir = File(context.filesDir, "projects/$projectId")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun buildsDir(): File {
        val dir = File(context.filesDir, "builds")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    suspend fun populateTemplate(
        projectId: String,
        projectName: String,
        template: ProjectTemplate
    ): String = withContext(Dispatchers.IO) {
        val dir = projectDir(projectId)
        when (template) {
            ProjectTemplate.BASE_HTML -> {
                File(dir, "index.html").writeText(baseHtmlTemplate(projectName))
                File(dir, "style.css").writeText(baseCssTemplate())
                File(dir, "app.js").writeText(baseJsTemplate(projectName))
                "index.html"
            }
            ProjectTemplate.PHP_STARTER -> {
                File(dir, "index.php").writeText(phpIndexTemplate(projectName))
                File(dir, "api.php").writeText(phpApiTemplate(projectName))
                File(dir, "style.css").writeText(baseCssTemplate())
                File(dir, "app.js").writeText(phpJsTemplate())
                "index.php"
            }
            ProjectTemplate.IMAGE_GALLERY -> {
                File(dir, "index.html").writeText(galleryHtmlTemplate(projectName))
                File(dir, "style.css").writeText(galleryCssTemplate())
                File(dir, "app.js").writeText(galleryJsTemplate())
                "index.html"
            }
        }
    }

    suspend fun listFiles(projectId: String, entrypoint: String): List<ProjectFileItem> =
        withContext(Dispatchers.IO) {
            val root = projectDir(projectId)
            if (!root.exists()) return@withContext emptyList()
            root.walkTopDown()
                .filter { it.isFile }
                .map { file ->
                    val rel = file.relativeTo(root).path.replace(File.separatorChar, '/')
                    ProjectFileItem(
                        name = file.name,
                        relativePath = rel,
                        absolutePath = file.absolutePath,
                        sizeBytes = file.length(),
                        lastModified = file.lastModified(),
                        type = ProjectFileType.fromFileName(file.name),
                        isEntrypoint = rel.equals(entrypoint, ignoreCase = true)
                    )
                }
                .sortedWith(
                    compareByDescending<ProjectFileItem> { it.isEntrypoint }
                        .thenBy { it.relativePath.lowercase() }
                )
                .toList()
        }

    suspend fun readTextFile(projectId: String, relativePath: String): String =
        withContext(Dispatchers.IO) {
            val file = resolveSafeFile(projectId, relativePath)
            if (file.exists() && file.isFile) file.readText() else ""
        }

    suspend fun writeTextFile(projectId: String, relativePath: String, content: String) =
        withContext(Dispatchers.IO) {
            val file = resolveSafeFile(projectId, relativePath)
            file.parentFile?.mkdirs()
            file.writeText(content)
        }

    suspend fun deleteFile(projectId: String, relativePath: String): Boolean =
        withContext(Dispatchers.IO) {
            val file = resolveSafeFile(projectId, relativePath)
            if (file.exists()) file.delete() else false
        }

    suspend fun deleteProjectFolder(projectId: String) = withContext(Dispatchers.IO) {
        val dir = File(context.filesDir, "projects/$projectId")
        if (dir.exists()) dir.deleteRecursively()
    }

    suspend fun importUriList(projectId: String, uris: List<Uri>): Int = withContext(Dispatchers.IO) {
        val root = projectDir(projectId)
        var importedCount = 0
        for (uri in uris) {
            val displayName = queryDisplayName(uri) ?: "imported_${System.currentTimeMillis()}"
            if (displayName.endsWith(".zip", ignoreCase = true)) {
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    ZipInputStream(stream).use { zis ->
                        var entry = zis.nextEntry
                        while (entry != null) {
                            if (!entry.isDirectory) {
                                val sanitized = entry.name.replace("..", "").trimStart('/')
                                if (sanitized.isNotEmpty() && !sanitized.startsWith("__MACOSX")) {
                                    val dest = File(root, sanitized).canonicalFile
                                    if (dest.path.startsWith(root.canonicalPath)) {
                                        dest.parentFile?.mkdirs()
                                        dest.outputStream().use { out -> zis.copyTo(out) }
                                        importedCount++
                                    }
                                }
                            }
                            zis.closeEntry()
                            entry = zis.nextEntry
                        }
                    }
                }
            } else {
                val safeName = displayName.replace("/", "_").replace("..", "")
                val dest = File(root, safeName)
                context.contentResolver.openInputStream(uri)?.use { input ->
                    dest.outputStream().use { output -> input.copyTo(output) }
                    importedCount++
                }
            }
        }
        importedCount
    }

    suspend fun saveCustomIcon(projectId: String, uri: Uri): String? = withContext(Dispatchers.IO) {
        val dir = File(context.filesDir, "icons")
        if (!dir.exists()) dir.mkdirs()
        val dest = File(dir, "$projectId.png")
        context.contentResolver.openInputStream(uri)?.use { input ->
            dest.outputStream().use { output -> input.copyTo(output) }
            dest.absolutePath
        }
    }

    suspend fun clearAppCache(): Long = withContext(Dispatchers.IO) {
        var cleared = 0L
        fun deleteChildren(dir: File) {
            dir.listFiles()?.forEach { child ->
                cleared += if (child.isDirectory) child.walkTopDown().sumOf { it.length() } else child.length()
                child.deleteRecursively()
            }
        }
        deleteChildren(context.cacheDir)
        context.codeCacheDir.let { if (it.exists()) deleteChildren(it) }
        val webviewDir = File(context.dataDir, "app_webview")
        if (webviewDir.exists()) {
            val cache = File(webviewDir, "Cache")
            if (cache.exists()) deleteChildren(cache)
        }
        cleared
    }

    private fun resolveSafeFile(projectId: String, relativePath: String): File {
        val root = projectDir(projectId).canonicalFile
        val candidate = File(root, relativePath.trimStart('/')).canonicalFile
        require(candidate.path.startsWith(root.path)) { "Invalid path traversal" }
        return candidate
    }

    private fun queryDisplayName(uri: Uri): String? {
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (index >= 0 && cursor.moveToFirst()) {
                return cursor.getString(index)
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/')
    }

    private fun baseHtmlTemplate(projectName: String): String = """
<!DOCTYPE html>
<html lang="en">
<head>
  <meta charset="UTF-8" />
  <meta name="viewport" content="width=device-width, initial-scale=1.0" />
  <title>$projectName</title>
  <link rel="stylesheet" href="style.css" />
</head>
<body>
  <main class="container">
    <span class="badge">HTML5 App</span>
    <h1>$projectName</h1>
    <p>Built with Web2APK. Edit <code>index.html</code>, <code>style.css</code>, and <code>app.js</code> anytime.</p>
    <button id="actionBtn" type="button">Tap Counter: 0</button>
  </main>
  <script src="app.js"></script>
</body>
</html>
""".trimIndent()

    private fun baseCssTemplate(): String = """
* { box-sizing: border-box; }
body {
  margin: 0;
  font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif;
  background: linear-gradient(145deg, #f8fafc, #e2e8f0);
  color: #0f172a;
  min-height: 100vh;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 20px;
}
.container {
  width: 100%;
  max-width: 440px;
  background: #ffffff;
  border-radius: 24px;
  padding: 28px;
  box-shadow: 0 18px 40px rgba(15, 23, 42, 0.08);
}
.badge {
  display: inline-block;
  padding: 4px 12px;
  border-radius: 999px;
  background: #dbeafe;
  color: #1d4ed8;
  font-size: 12px;
  font-weight: 700;
}
h1 { margin: 12px 0 8px; font-size: 26px; }
p { color: #475569; line-height: 1.5; }
button, input[type="submit"] {
  width: 100%;
  margin-top: 16px;
  padding: 14px 18px;
  border: 0;
  border-radius: 14px;
  background: #0b74e5;
  color: #ffffff;
  font-size: 15px;
  font-weight: 600;
  cursor: pointer;
}
input[type="text"] {
  width: 100%;
  padding: 12px 14px;
  border-radius: 12px;
  border: 1px solid #cbd5e1;
  font-size: 15px;
  margin-top: 10px;
}
.card {
  margin-top: 16px;
  padding: 14px;
  border-radius: 14px;
  background: #f1f5f9;
  font-size: 14px;
}
""".trimIndent()

    private fun baseJsTemplate(projectName: String): String = """
let count = 0;
const btn = document.getElementById("actionBtn");
if (btn) {
  btn.addEventListener("click", () => {
    count++;
    btn.textContent = "Tap Counter: " + count;
  });
}
console.log("$projectName initialized");
""".trimIndent()

    private fun phpIndexTemplate(projectName: String): String = """
<?php
session_start();
if (!isset(${'$'}_SESSION['visits'])) {
    ${'$'}_SESSION['visits'] = 0;
}
${'$'}_SESSION['visits']++;

${'$'}greeting = "Welcome to $projectName";
${'$'}user = isset(${'$'}_POST['username']) ? htmlspecialchars(trim(${'$'}_POST['username'])) : "";
if (${'$'}user !== "") {
    ${'$'}greeting = "Hello, " . ${'$'}user . "!";
}
${'$'}serverTime = date("Y-m-d H:i:s");
?>
<!DOCTYPE html>
<html lang="en">
<head>
  <meta charset="UTF-8" />
  <meta name="viewport" content="width=device-width, initial-scale=1.0" />
  <title><?= htmlspecialchars("$projectName") ?></title>
  <link rel="stylesheet" href="style.css" />
</head>
<body>
  <main class="container">
    <span class="badge">PHP Runtime Active</span>
    <h1><?= ${'$'}greeting ?></h1>
    <p>Server time: <strong><?= ${'$'}serverTime ?></strong> &bull; Session views: <strong><?= ${'$'}_SESSION['visits'] ?></strong></p>

    <form method="POST" action="index.php">
      <input type="text" name="username" placeholder="Enter your name (PHP POST)..." value="<?= ${'$'}user ?>" />
      <input type="submit" value="Submit to PHP" />
    </form>

    <button id="apiBtn" type="button">Fetch JSON from api.php</button>
    <div id="apiResult" class="card">Tap the button above to test <code>api.php</code>.</div>
  </main>
  <script src="app.js"></script>
</body>
</html>
""".trimIndent()

    private fun phpApiTemplate(projectName: String): String = """
<?php
header("Content-Type: application/json");
${'$'}items = ["HTML5", "PHP 8 Engine", "APK + AAB Builder", "RSA-2048 Signed"];
echo json_encode([
    "app" => "$projectName",
    "status" => "ok",
    "timestamp" => date("H:i:s"),
    "features" => ${'$'}items
]);
?>
""".trimIndent()

    private fun phpJsTemplate(): String = """
const apiBtn = document.getElementById("apiBtn");
const apiResult = document.getElementById("apiResult");
if (apiBtn && apiResult) {
  apiBtn.addEventListener("click", async () => {
    try {
      const res = await fetch("api.php");
      const data = await res.json();
      apiResult.innerHTML = "<strong>" + data.app + "</strong> (" + data.timestamp + ")<br/>" +
        data.features.join(" &bull; ");
    } catch (e) {
      apiResult.textContent = "Error: " + e.message;
    }
  });
}
""".trimIndent()

    private fun galleryHtmlTemplate(projectName: String): String = """
<!DOCTYPE html>
<html lang="en">
<head>
  <meta charset="UTF-8" />
  <meta name="viewport" content="width=device-width, initial-scale=1.0" />
  <title>$projectName Gallery</title>
  <link rel="stylesheet" href="style.css" />
</head>
<body>
  <header class="topbar">
    <h1>$projectName</h1>
    <p>Import images in your workspace to showcase them here.</p>
  </header>
  <section id="gallery" class="grid">
    <div class="tile" style="--bg:#e11d48"><span>01</span><strong>Design</strong></div>
    <div class="tile" style="--bg:#0b74e5"><span>02</span><strong>Preview</strong></div>
    <div class="tile" style="--bg:#059669"><span>03</span><strong>Package</strong></div>
    <div class="tile" style="--bg:#d97706"><span>04</span><strong>Publish</strong></div>
  </section>
  <script src="app.js"></script>
</body>
</html>
""".trimIndent()

    private fun galleryCssTemplate(): String = """
body { margin: 0; font-family: system-ui, sans-serif; background: #0f172a; color: #f8fafc; padding: 20px; }
.topbar h1 { margin: 0 0 6px; font-size: 24px; }
.topbar p { margin: 0 0 20px; color: #94a3b8; font-size: 14px; }
.grid { display: grid; grid-template-columns: repeat(2, 1fr); gap: 14px; }
.tile {
  aspect-ratio: 1 / 1;
  border-radius: 20px;
  background: var(--bg);
  padding: 18px;
  display: flex;
  flex-direction: column;
  justify-content: space-between;
  font-weight: 700;
}
.tile span { opacity: 0.75; font-size: 13px; }
.tile strong { font-size: 18px; }
""".trimIndent()

    private fun galleryJsTemplate(): String = """
document.querySelectorAll(".tile").forEach(tile => {
  tile.addEventListener("click", () => {
    tile.style.transform = "scale(0.96)";
    setTimeout(() => tile.style.transform = "scale(1)", 160);
  });
});
""".trimIndent()
}
