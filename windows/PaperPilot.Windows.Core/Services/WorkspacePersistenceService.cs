using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using Microsoft.Data.Sqlite;
using PaperPilot.Windows.Models;

namespace PaperPilot.Windows.Services;

/// <summary>
/// Local SQLite persistence for PaperPilot Windows:
/// - Recent Documents history (never deletes user originals)
/// - Favorites
/// - Real application Activity Log
/// - Persistent App Settings (theme, save dir, quota, OCR language, window size)
/// - Dynamic Storage Usage calculation from actual managed files & cache
/// </summary>
public sealed class WorkspacePersistenceService
{
    public string AppDataDirectory { get; }
    public string ManagedWorkspaceDirectory { get; }
    public string CacheDirectory { get; }
    public string SignaturesDirectory { get; }
    public string DatabasePath { get; }

    public WorkspacePersistenceService(string? customAppDataRoot = null)
    {
        AppDataDirectory = string.IsNullOrWhiteSpace(customAppDataRoot)
            ? Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), "PaperPilot")
            : customAppDataRoot;
        ManagedWorkspaceDirectory = Path.Combine(AppDataDirectory, "Workspace");
        CacheDirectory = Path.Combine(AppDataDirectory, "Cache");
        SignaturesDirectory = Path.Combine(AppDataDirectory, "Signatures");
        DatabasePath = Path.Combine(AppDataDirectory, "paperpilot.db");

        Directory.CreateDirectory(AppDataDirectory);
        Directory.CreateDirectory(ManagedWorkspaceDirectory);
        Directory.CreateDirectory(CacheDirectory);
        Directory.CreateDirectory(SignaturesDirectory);

        InitializeSchema();
    }

    private SqliteConnection OpenConnection()
    {
        var conn = new SqliteConnection($"Data Source={DatabasePath}");
        conn.Open();
        return conn;
    }

    private void InitializeSchema()
    {
        using var conn = OpenConnection();
        using var cmd = conn.CreateCommand();
        cmd.CommandText = @"
            CREATE TABLE IF NOT EXISTS recent_documents (
                file_path TEXT PRIMARY KEY,
                file_name TEXT NOT NULL,
                folder_name TEXT NOT NULL,
                file_size_bytes INTEGER NOT NULL,
                last_opened_utc TEXT NOT NULL,
                is_favorite INTEGER NOT NULL DEFAULT 0
            );
            CREATE TABLE IF NOT EXISTS activity_log (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                action_type TEXT NOT NULL,
                title TEXT NOT NULL,
                file_name TEXT NOT NULL,
                detail TEXT NOT NULL,
                timestamp_utc TEXT NOT NULL,
                glyph TEXT NOT NULL,
                accent_kind TEXT NOT NULL
            );
            CREATE TABLE IF NOT EXISTS app_settings (
                key TEXT PRIMARY KEY,
                value TEXT NOT NULL
            );
            CREATE TABLE IF NOT EXISTS saved_signatures (
                id TEXT PRIMARY KEY,
                name TEXT NOT NULL,
                kind TEXT NOT NULL,
                image_path TEXT,
                typed_text TEXT,
                font_family TEXT NOT NULL,
                color_hex TEXT NOT NULL,
                created_utc TEXT NOT NULL
            );";
        cmd.ExecuteNonQuery();
    }

    public void RecordOpenedDocument(string filePath)
    {
        if (string.IsNullOrWhiteSpace(filePath) || !File.Exists(filePath)) return;
        var info = new FileInfo(filePath);
        string folderName = Path.GetFileName(info.DirectoryName) ?? "Local";

        using var conn = OpenConnection();
        using var cmd = conn.CreateCommand();
        cmd.CommandText = @"
            INSERT INTO recent_documents (file_path, file_name, folder_name, file_size_bytes, last_opened_utc, is_favorite)
            VALUES ($path, $name, $folder, $size, $ts, COALESCE((SELECT is_favorite FROM recent_documents WHERE file_path = $path), 0))
            ON CONFLICT(file_path) DO UPDATE SET
                file_name = excluded.file_name,
                folder_name = excluded.folder_name,
                file_size_bytes = excluded.file_size_bytes,
                last_opened_utc = excluded.last_opened_utc;";
        cmd.Parameters.AddWithValue("$path", info.FullName);
        cmd.Parameters.AddWithValue("$name", info.Name);
        cmd.Parameters.AddWithValue("$folder", folderName);
        cmd.Parameters.AddWithValue("$size", info.Length);
        cmd.Parameters.AddWithValue("$ts", DateTime.UtcNow.ToString("O"));
        cmd.ExecuteNonQuery();
    }

    public void UpdateDocumentPathAfterRename(string oldPath, string newPath)
    {
        if (!File.Exists(newPath)) return;
        var info = new FileInfo(newPath);
        using var conn = OpenConnection();
        using var cmd = conn.CreateCommand();
        cmd.CommandText = @"
            UPDATE recent_documents
            SET file_path = $newPath, file_name = $newName, file_size_bytes = $size, last_opened_utc = $ts
            WHERE file_path = $oldPath;";
        cmd.Parameters.AddWithValue("$newPath", info.FullName);
        cmd.Parameters.AddWithValue("$newName", info.Name);
        cmd.Parameters.AddWithValue("$size", info.Length);
        cmd.Parameters.AddWithValue("$ts", DateTime.UtcNow.ToString("O"));
        cmd.Parameters.AddWithValue("$oldPath", oldPath);
        cmd.ExecuteNonQuery();
    }

    public bool ToggleFavorite(string filePath)
    {
        using var conn = OpenConnection();
        int current = 0;
        using (var check = conn.CreateCommand())
        {
            check.CommandText = "SELECT is_favorite FROM recent_documents WHERE file_path = $path;";
            check.Parameters.AddWithValue("$path", filePath);
            var scalar = check.ExecuteScalar();
            if (scalar is long l) current = (int)l;
            else if (File.Exists(filePath))
            {
                RecordOpenedDocument(filePath);
            }
        }

        int next = current == 1 ? 0 : 1;
        using var upd = conn.CreateCommand();
        upd.CommandText = "UPDATE recent_documents SET is_favorite = $fav WHERE file_path = $path;";
        upd.Parameters.AddWithValue("$fav", next);
        upd.Parameters.AddWithValue("$path", filePath);
        upd.ExecuteNonQuery();
        return next == 1;
    }

    public void RemoveFromRecentHistory(string filePath)
    {
        using var conn = OpenConnection();
        using var cmd = conn.CreateCommand();
        cmd.CommandText = "DELETE FROM recent_documents WHERE file_path = $path;";
        cmd.Parameters.AddWithValue("$path", filePath);
        cmd.ExecuteNonQuery();
    }

    public void ClearRecentHistory(bool keepFavorites = true)
    {
        using var conn = OpenConnection();
        using var cmd = conn.CreateCommand();
        cmd.CommandText = keepFavorites
            ? "DELETE FROM recent_documents WHERE is_favorite = 0;"
            : "DELETE FROM recent_documents;";
        cmd.ExecuteNonQuery();
    }

    public IReadOnlyList<LocalPdfFileItem> GetRecentDocuments(int limit = 100)
    {
        var items = new List<LocalPdfFileItem>();
        using var conn = OpenConnection();
        using var cmd = conn.CreateCommand();
        cmd.CommandText = @"
            SELECT file_path, file_name, folder_name, file_size_bytes, last_opened_utc, is_favorite
            FROM recent_documents
            ORDER BY last_opened_utc DESC
            LIMIT $limit;";
        cmd.Parameters.AddWithValue("$limit", limit);
        using var reader = cmd.ExecuteReader();
        while (reader.Read())
        {
            string path = reader.GetString(0);
            long size = File.Exists(path) ? new FileInfo(path).Length : reader.GetInt64(3);
            DateTime ts = DateTime.TryParse(reader.GetString(4), out var parsed) ? parsed.ToUniversalTime() : DateTime.UtcNow;
            items.Add(new LocalPdfFileItem(
                FilePath: path,
                FileName: reader.GetString(1),
                FolderName: reader.GetString(2),
                FileSizeBytes: size,
                LastOpenedUtc: ts,
                IsFavorite: reader.GetInt64(5) == 1
            ));
        }
        return items;
    }

    public void RecordActivity(string actionType, string title, string fileName, string detail, string glyph, string accentKind)
    {
        using var conn = OpenConnection();
        using var cmd = conn.CreateCommand();
        cmd.CommandText = @"
            INSERT INTO activity_log (action_type, title, file_name, detail, timestamp_utc, glyph, accent_kind)
            VALUES ($action, $title, $file, $detail, $ts, $glyph, $accent);";
        cmd.Parameters.AddWithValue("$action", actionType);
        cmd.Parameters.AddWithValue("$title", title);
        cmd.Parameters.AddWithValue("$file", fileName);
        cmd.Parameters.AddWithValue("$detail", detail);
        cmd.Parameters.AddWithValue("$ts", DateTime.UtcNow.ToString("O"));
        cmd.Parameters.AddWithValue("$glyph", glyph);
        cmd.Parameters.AddWithValue("$accent", accentKind);
        cmd.ExecuteNonQuery();
    }

    public IReadOnlyList<ActivityLogEntry> GetRecentActivity(int limit = 25)
    {
        var list = new List<ActivityLogEntry>();
        using var conn = OpenConnection();
        using var cmd = conn.CreateCommand();
        cmd.CommandText = @"
            SELECT id, action_type, title, file_name, detail, timestamp_utc, glyph, accent_kind
            FROM activity_log
            ORDER BY id DESC
            LIMIT $limit;";
        cmd.Parameters.AddWithValue("$limit", limit);
        using var reader = cmd.ExecuteReader();
        while (reader.Read())
        {
            DateTime ts = DateTime.TryParse(reader.GetString(5), out var parsed) ? parsed.ToUniversalTime() : DateTime.UtcNow;
            list.Add(new ActivityLogEntry(
                Id: reader.GetInt64(0),
                ActionType: reader.GetString(1),
                Title: reader.GetString(2),
                FileName: reader.GetString(3),
                Detail: reader.GetString(4),
                TimestampUtc: ts,
                Glyph: reader.GetString(6),
                AccentKind: reader.GetString(7)
            ));
        }
        return list;
    }

    public void ClearActivityLog()
    {
        using var conn = OpenConnection();
        using var cmd = conn.CreateCommand();
        cmd.CommandText = "DELETE FROM activity_log;";
        cmd.ExecuteNonQuery();
    }

    public AppSettingsModel LoadSettings()
    {
        var map = new Dictionary<string, string>(StringComparer.OrdinalIgnoreCase);
        using var conn = OpenConnection();
        using var cmd = conn.CreateCommand();
        cmd.CommandText = "SELECT key, value FROM app_settings;";
        using var reader = cmd.ExecuteReader();
        while (reader.Read())
            map[reader.GetString(0)] = reader.GetString(1);

        var defaultSaveDir = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.MyDocuments), "PaperPilot");
        return new AppSettingsModel(
            Theme: map.TryGetValue("theme", out var t) && Enum.TryParse<AppThemePreference>(t, out var tp) ? tp : AppThemePreference.Light,
            DefaultSaveDirectory: map.TryGetValue("default_save_dir", out var d) && !string.IsNullOrWhiteSpace(d) ? d : defaultSaveDir,
            StorageQuotaBytes: map.TryGetValue("storage_quota_bytes", out var q) && long.TryParse(q, out var ql) && ql > 0 ? ql : 10L * 1024L * 1024L * 1024L,
            OcrLanguageTag: map.TryGetValue("ocr_lang", out var lang) && !string.IsNullOrWhiteSpace(lang) ? lang : "en-US",
            RememberWindowSize: !map.TryGetValue("remember_window", out var rw) || rw == "true",
            WindowWidth: map.TryGetValue("window_width", out var ww) && int.TryParse(ww, out var wwi) ? Math.Clamp(wwi, 960, 3840) : 1360,
            WindowHeight: map.TryGetValue("window_height", out var wh) && int.TryParse(wh, out var whi) ? Math.Clamp(whi, 640, 2160) : 840,
            OnlineAiEnabled: map.TryGetValue("online_ai_enabled", out var ai) && ai == "true"
        );
    }

    public void SaveSettings(AppSettingsModel settings)
    {
        var pairs = new (string Key, string Val)[]
        {
            ("theme", settings.Theme.ToString()),
            ("default_save_dir", settings.DefaultSaveDirectory),
            ("storage_quota_bytes", settings.StorageQuotaBytes.ToString()),
            ("ocr_lang", settings.OcrLanguageTag),
            ("remember_window", settings.RememberWindowSize ? "true" : "false"),
            ("window_width", settings.WindowWidth.ToString()),
            ("window_height", settings.WindowHeight.ToString()),
            ("online_ai_enabled", settings.OnlineAiEnabled ? "true" : "false")
        };

        using var conn = OpenConnection();
        using var tx = conn.BeginTransaction();
        foreach (var (k, v) in pairs)
        {
            using var cmd = conn.CreateCommand();
            cmd.Transaction = tx;
            cmd.CommandText = "INSERT INTO app_settings (key, value) VALUES ($k, $v) ON CONFLICT(key) DO UPDATE SET value = excluded.value;";
            cmd.Parameters.AddWithValue("$k", k);
            cmd.Parameters.AddWithValue("$v", v);
            cmd.ExecuteNonQuery();
        }
        tx.Commit();
    }

    public StorageUsageSummary CalculateStorageUsage()
    {
        var settings = LoadSettings();
        long managedBytes = SumDirectoryBytes(ManagedWorkspaceDirectory);
        long saveDirBytes = Directory.Exists(settings.DefaultSaveDirectory) ? SumDirectoryBytes(settings.DefaultSaveDirectory) : 0;
        long cacheBytes = SumDirectoryBytes(CacheDirectory);

        var recents = GetRecentDocuments(500);
        var countedPaths = new HashSet<string>(StringComparer.OrdinalIgnoreCase);
        long trackedExtraBytes = 0;
        int trackedExistingCount = 0;

        foreach (var r in recents)
        {
            if (!File.Exists(r.FilePath) || !countedPaths.Add(r.FilePath)) continue;
            trackedExistingCount++;
            bool insideManaged = r.FilePath.StartsWith(ManagedWorkspaceDirectory, StringComparison.OrdinalIgnoreCase)
                || r.FilePath.StartsWith(settings.DefaultSaveDirectory, StringComparison.OrdinalIgnoreCase);
            if (!insideManaged)
            {
                trackedExtraBytes += new FileInfo(r.FilePath).Length;
            }
        }

        long totalUsed = managedBytes + saveDirBytes + cacheBytes + trackedExtraBytes;
        long driveFreeBytes = GetDriveFreeBytes(settings.DefaultSaveDirectory);
        return new StorageUsageSummary(
            UsedBytes: totalUsed,
            QuotaBytes: settings.StorageQuotaBytes,
            TrackedDocumentCount: trackedExistingCount,
            ManagedWorkspaceBytes: managedBytes + saveDirBytes,
            CacheBytes: cacheBytes,
            DriveFreeBytes: driveFreeBytes
        );
    }

    public bool DeleteDocumentFromDisk(string filePath)
    {
        if (string.IsNullOrWhiteSpace(filePath)) return false;
        bool deleted = false;
        if (File.Exists(filePath))
        {
            File.Delete(filePath);
            deleted = true;
        }
        RemoveFromRecentHistory(filePath);
        return deleted;
    }

    private static long GetDriveFreeBytes(string path)
    {
        try
        {
            string? root = Path.GetPathRoot(string.IsNullOrWhiteSpace(path) ? AppContext.BaseDirectory : path);
            if (string.IsNullOrWhiteSpace(root)) return 0;
            var drive = new DriveInfo(root);
            return drive.IsReady ? drive.AvailableFreeSpace : 0;
        }
        catch
        {
            return 0;
        }
    }

    public long ClearCache()
    {
        long freed = 0;
        if (!Directory.Exists(CacheDirectory)) return 0;
        foreach (var file in Directory.EnumerateFiles(CacheDirectory, "*", SearchOption.AllDirectories))
        {
            try
            {
                freed += new FileInfo(file).Length;
                File.Delete(file);
            }
            catch
            {
                // Ignore locked cache files
            }
        }
        return freed;
    }

    private static long SumDirectoryBytes(string dir)
    {
        if (!Directory.Exists(dir)) return 0;
        long total = 0;
        try
        {
            foreach (var f in Directory.EnumerateFiles(dir, "*", SearchOption.AllDirectories))
            {
                try { total += new FileInfo(f).Length; } catch { }
            }
        }
        catch { }
        return total;
    }

    // ==================== SAVED SIGNATURES LIBRARY ====================

    public SavedSignatureRecord SaveSignature(
        string name,
        string kind,
        string? sourceImagePath,
        string? typedText,
        string fontFamily = "Segoe Script",
        string colorHex = "#0F172A")
    {
        string id = Guid.NewGuid().ToString("N");
        string? storedImagePath = null;
        if (!string.IsNullOrWhiteSpace(sourceImagePath) && File.Exists(sourceImagePath))
        {
            string ext = Path.GetExtension(sourceImagePath);
            if (string.IsNullOrWhiteSpace(ext)) ext = ".png";
            storedImagePath = Path.Combine(SignaturesDirectory, $"sig_{id}{ext}");
            File.Copy(sourceImagePath, storedImagePath, overwrite: true);
        }

        var created = DateTimeOffset.UtcNow;
        using var conn = OpenConnection();
        using var cmd = conn.CreateCommand();
        cmd.CommandText = @"
            INSERT INTO saved_signatures (id, name, kind, image_path, typed_text, font_family, color_hex, created_utc)
            VALUES ($id, $name, $kind, $img, $txt, $font, $color, $ts);";
        cmd.Parameters.AddWithValue("$id", id);
        cmd.Parameters.AddWithValue("$name", string.IsNullOrWhiteSpace(name) ? "My Signature" : name.Trim());
        cmd.Parameters.AddWithValue("$kind", kind);
        cmd.Parameters.AddWithValue("$img", (object?)storedImagePath ?? DBNull.Value);
        cmd.Parameters.AddWithValue("$txt", (object?)typedText ?? DBNull.Value);
        cmd.Parameters.AddWithValue("$font", fontFamily);
        cmd.Parameters.AddWithValue("$color", colorHex);
        cmd.Parameters.AddWithValue("$ts", created.ToString("O"));
        cmd.ExecuteNonQuery();

        return new SavedSignatureRecord(id, string.IsNullOrWhiteSpace(name) ? "My Signature" : name.Trim(), kind, storedImagePath, typedText, fontFamily, colorHex, created);
    }

    public IReadOnlyList<SavedSignatureRecord> GetSavedSignatures()
    {
        var list = new List<SavedSignatureRecord>();
        using var conn = OpenConnection();
        using var cmd = conn.CreateCommand();
        cmd.CommandText = "SELECT id, name, kind, image_path, typed_text, font_family, color_hex, created_utc FROM saved_signatures ORDER BY created_utc DESC;";
        using var r = cmd.ExecuteReader();
        while (r.Read())
        {
            string? imgPath = r.IsDBNull(3) ? null : r.GetString(3);
            if (imgPath is not null && !File.Exists(imgPath))
                imgPath = null;

            DateTimeOffset.TryParse(r.GetString(7), out var ts);
            list.Add(new SavedSignatureRecord(
                Id: r.GetString(0),
                Name: r.GetString(1),
                Kind: r.GetString(2),
                ImagePath: imgPath,
                TypedText: r.IsDBNull(4) ? null : r.GetString(4),
                FontFamily: r.GetString(5),
                ColorHex: r.GetString(6),
                CreatedAt: ts));
        }
        return list;
    }

    public bool DeleteSavedSignature(string id)
    {
        string? imgPath = null;
        using var conn = OpenConnection();
        using (var sel = conn.CreateCommand())
        {
            sel.CommandText = "SELECT image_path FROM saved_signatures WHERE id = $id;";
            sel.Parameters.AddWithValue("$id", id);
            imgPath = sel.ExecuteScalar() as string;
        }
        using var del = conn.CreateCommand();
        del.CommandText = "DELETE FROM saved_signatures WHERE id = $id;";
        del.Parameters.AddWithValue("$id", id);
        int affected = del.ExecuteNonQuery();

        if (!string.IsNullOrWhiteSpace(imgPath) && File.Exists(imgPath))
        {
            try { File.Delete(imgPath); } catch { }
        }
        return affected > 0;
    }
}
