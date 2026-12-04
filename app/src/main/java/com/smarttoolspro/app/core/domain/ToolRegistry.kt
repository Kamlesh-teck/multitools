package com.smarttoolspro.app.core.domain

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector

enum class ToolCategory(
    val id: String,
    val title: String,
    val icon: ImageVector,
    val accentColor: Color
) {
    PDF("pdf", "PDF Tools", Icons.Rounded.PictureAsPdf, Color(0xFFE53935)),
    SCANNER("scanner", "Document Scanner", Icons.Rounded.DocumentScanner, Color(0xFF1E88E5)),
    IMAGE("image", "Image Editor", Icons.Rounded.Image, Color(0xFF8E24AA)),
    TEXT("text", "Text & Docs", Icons.Rounded.Description, Color(0xFF00897B)),
    FILES("files", "File Manager", Icons.Rounded.Folder, Color(0xFFFB8C00)),
    AUDIO("audio", "Audio Tools", Icons.Rounded.AudioFile, Color(0xFFD81B60)),
    VIDEO("video", "Video Tools", Icons.Rounded.VideoLibrary, Color(0xFF3949AB)),
    VIDEO("video", "Video Tools", Icons.Rounded.VideoLibrary, Color(0xFF3949AB)),
    UTILITIES("utilities", "Calculators & Daily", Icons.Rounded.Calculate, Color(0xFF00ACC1))
}

data class ToolItem(
    val id: String,
    val title: String,
    val subtitle: String,
    val category: ToolCategory,
    val icon: ImageVector
)

object ToolRegistry {

    val allTools: List<ToolItem> = listOf(
        // 1. PDF TOOLS (15)
        ToolItem("pdf_img_to_pdf", "Image to PDF", "Convert photos into a PDF", ToolCategory.PDF, Icons.Rounded.PhotoLibrary),
        ToolItem("pdf_text_to_pdf", "Text to PDF", "Create PDF from plain text", ToolCategory.PDF, Icons.Rounded.TextSnippet),
        ToolItem("pdf_viewer", "PDF Viewer", "Read and inspect PDF files", ToolCategory.PDF, Icons.Rounded.Visibility),
        ToolItem("pdf_merger", "PDF Merger", "Combine multiple PDFs", ToolCategory.PDF, Icons.Rounded.CallMerge),
        ToolItem("pdf_splitter", "PDF Splitter", "Split PDF by page ranges", ToolCategory.PDF, Icons.Rounded.CallSplit),
        ToolItem("pdf_compressor", "PDF Compressor", "Reduce PDF file size", ToolCategory.PDF, Icons.Rounded.Compress),
        ToolItem("pdf_reorder", "PDF Page Reorder", "Rearrange PDF pages", ToolCategory.PDF, Icons.Rounded.SwapVert),
        ToolItem("pdf_rotate", "PDF Rotate", "Rotate PDF pages", ToolCategory.PDF, Icons.Rounded.RotateRight),
        ToolItem("pdf_lock", "PDF Lock", "Password protect PDF", ToolCategory.PDF, Icons.Rounded.Lock),
        ToolItem("pdf_unlock", "PDF Unlock", "Remove PDF password", ToolCategory.PDF, Icons.Rounded.LockOpen),
        ToolItem("pdf_extract", "PDF Page Extractor", "Extract selected pages", ToolCategory.PDF, Icons.Rounded.ContentCut),
        ToolItem("pdf_to_images", "PDF to Images", "Export PDF pages as PNG", ToolCategory.PDF, Icons.Rounded.Collections),
        ToolItem("pdf_metadata", "PDF Metadata Viewer", "View PDF info & properties", ToolCategory.PDF, Icons.Rounded.Info),
        ToolItem("pdf_signature", "PDF Signature", "Draw & stamp signature", ToolCategory.PDF, Icons.Rounded.Draw),
        ToolItem("pdf_watermark", "PDF Watermark", "Add text watermark", ToolCategory.PDF, Icons.Rounded.BrandingWatermark),

        // 2. DOCUMENT SCANNER (13)
        ToolItem("scan_hd", "HD Document Scanner", "High-res camera scan", ToolCategory.SCANNER, Icons.Rounded.CameraAlt),
        ToolItem("scan_edge", "Auto Edge Detection", "Detect document borders", ToolCategory.SCANNER, Icons.Rounded.CropFree),
        ToolItem("scan_manual_crop", "Manual Crop", "4-corner perspective crop", ToolCategory.SCANNER, Icons.Rounded.Crop),
        ToolItem("scan_auto_crop", "Auto Crop", "Automatic page framing", ToolCategory.SCANNER, Icons.Rounded.AutoFixHigh),
        ToolItem("scan_enhance", "Document Enhancement", "Boost clarity & contrast", ToolCategory.SCANNER, Icons.Rounded.Tune),
        ToolItem("scan_bw", "Black & White Filter", "Crisp B&W document look", ToolCategory.SCANNER, Icons.Rounded.Contrast),
        ToolItem("scan_grayscale", "Grayscale Filter", "Clean grayscale output", ToolCategory.SCANNER, Icons.Rounded.FilterBAndW),
        ToolItem("scan_multipage", "Multi-page Scanner", "Scan & reorder multiple pages", ToolCategory.SCANNER, Icons.Rounded.FileCopy),
        ToolItem("scan_ocr", "OCR Text Recognition", "Extract text from image", ToolCategory.SCANNER, Icons.Rounded.TextFields),
        ToolItem("scan_qr", "QR Code Scanner", "Scan QR & barcodes", ToolCategory.SCANNER, Icons.Rounded.QrCodeScanner),
        ToolItem("scan_passport", "Passport Photo Maker", "Standard passport sizing", ToolCategory.SCANNER, Icons.Rounded.Badge),
        ToolItem("scan_id_card", "ID Card Scanner", "Front & back on one page", ToolCategory.SCANNER, Icons.Rounded.CreditCard),
        ToolItem("scan_to_pdf", "Document to PDF", "Export scans as PDF", ToolCategory.SCANNER, Icons.Rounded.PictureAsPdf),

        // 3. IMAGE EDITOR (14)
        ToolItem("img_editor", "Photo Editor", "Full photo editing suite", ToolCategory.IMAGE, Icons.Rounded.Edit),
        ToolItem("img_crop", "Image Crop", "Crop with aspect ratios", ToolCategory.IMAGE, Icons.Rounded.Crop),
        ToolItem("img_resize", "Image Resize", "Change width & height", ToolCategory.IMAGE, Icons.Rounded.PhotoSizeSelectLarge),
        ToolItem("img_compress", "Image Compression", "Shrink size with quality slider", ToolCategory.IMAGE, Icons.Rounded.Compress),
        ToolItem("img_rotate", "Image Rotate", "Rotate & flip images", ToolCategory.IMAGE, Icons.Rounded.Rotate90DegreesCw),
        ToolItem("img_filters", "Image Filters", "Color presets & tones", ToolCategory.IMAGE, Icons.Rounded.PhotoFilter),
        ToolItem("img_brightness", "Brightness & Contrast", "Fine-tune lighting", ToolCategory.IMAGE, Icons.Rounded.Brightness6),
        ToolItem("img_bg_remove", "Background Remover", "On-device ML segmentation", ToolCategory.IMAGE, Icons.Rounded.AutoAwesome),
        ToolItem("img_passport", "Passport Photo Maker", "Create printable ID photos", ToolCategory.IMAGE, Icons.Rounded.Portrait),
        ToolItem("img_collage", "Photo Collage Maker", "Combine photos in grids", ToolCategory.IMAGE, Icons.Rounded.GridView),
        ToolItem("img_add_text", "Add Text to Image", "Overlay styled text", ToolCategory.IMAGE, Icons.Rounded.Title),
        ToolItem("img_convert", "Image Format Converter", "JPG, PNG, WEBP conversion", ToolCategory.IMAGE, Icons.Rounded.Transform),
        ToolItem("img_color_picker", "Color Picker", "Pick HEX & RGB from image", ToolCategory.IMAGE, Icons.Rounded.Colorize),
        ToolItem("img_watermark", "Watermark Maker", "Protect images with text", ToolCategory.IMAGE, Icons.Rounded.BrandingWatermark),

        // 4. TEXT & DOCUMENT EDITOR (16)
        ToolItem("txt_editor", "Text Editor", "Edit & save TXT files", ToolCategory.TEXT, Icons.Rounded.EditNote),
        ToolItem("txt_rich", "Rich Text Editor", "Formatted document editor", ToolCategory.TEXT, Icons.Rounded.FormatBold),
        ToolItem("txt_code", "Code Editor", "Syntax-highlighted code", ToolCategory.TEXT, Icons.Rounded.Code),
        ToolItem("txt_html", "HTML Editor", "Edit HTML with highlighting", ToolCategory.TEXT, Icons.Rounded.Html),
        ToolItem("txt_json", "JSON Viewer & Formatter", "Validate & pretty-print JSON", ToolCategory.TEXT, Icons.Rounded.DataObject),
        ToolItem("txt_xml", "XML Formatter", "Format & validate XML", ToolCategory.TEXT, Icons.Rounded.IntegrationInstructions),
        ToolItem("txt_markdown", "Markdown Editor", "Write & preview Markdown", ToolCategory.TEXT, Icons.Rounded.Article),
        ToolItem("txt_word_count", "Word Counter", "Count words & reading time", ToolCategory.TEXT, Icons.Rounded.FormatListNumbered),
        ToolItem("txt_char_count", "Character Counter", "Count chars, lines & bytes", ToolCategory.TEXT, Icons.Rounded.Abc),
        ToolItem("txt_case", "Case Converter", "UPPER, lower, Title, camelCase", ToolCategory.TEXT, Icons.Rounded.TextFormat),
        ToolItem("txt_find_replace", "Find & Replace", "Batch text & regex replace", ToolCategory.TEXT, Icons.Rounded.FindReplace),
        ToolItem("txt_compare", "Text Compare", "Line-by-line diff viewer", ToolCategory.TEXT, Icons.Rounded.CompareArrows),
        ToolItem("txt_to_pdf", "Text to PDF", "Export document as PDF", ToolCategory.TEXT, Icons.Rounded.PictureAsPdf),
        ToolItem("txt_tts", "Text to Speech", "Read text aloud offline", ToolCategory.TEXT, Icons.Rounded.RecordVoiceOver),
        ToolItem("txt_stt", "Speech to Text", "Dictate voice into text", ToolCategory.TEXT, Icons.Rounded.Mic),
        ToolItem("txt_notes", "Notes & Notepad", "Auto-saved local notes", ToolCategory.TEXT, Icons.Rounded.NoteAlt),

        // 5. FILE MANAGER (12)
        ToolItem("file_manager", "File Manager", "Browse SAF folders & files", ToolCategory.FILES, Icons.Rounded.FolderOpen),
        ToolItem("file_folders", "Folder Manager", "Create & organize folders", ToolCategory.FILES, Icons.Rounded.CreateNewFolder),
        ToolItem("file_search", "File Search", "Search inside chosen folder", ToolCategory.FILES, Icons.Rounded.Search),
        ToolItem("file_sorter", "File Sorter", "Sort by name, size or date", ToolCategory.FILES, Icons.Rounded.Sort),
        ToolItem("file_unzip", "ZIP Extractor", "Extract ZIP archives", ToolCategory.FILES, Icons.Rounded.FolderZip),
        ToolItem("file_zip", "ZIP Compressor", "Compress files into ZIP", ToolCategory.FILES, Icons.Rounded.Archive),
        ToolItem("file_renamer", "File Renamer", "Batch rename files safely", ToolCategory.FILES, Icons.Rounded.DriveFileRenameOutline),
        ToolItem("file_duplicates", "Duplicate File Finder", "Find identical files by hash", ToolCategory.FILES, Icons.Rounded.FileCopy),
        ToolItem("file_storage", "Storage Analyzer", "Inspect folder size breakdown", ToolCategory.FILES, Icons.Rounded.Storage),
        ToolItem("file_share", "File Share", "Share files via Android sheet", ToolCategory.FILES, Icons.Rounded.Share),
        ToolItem("file_props", "File Properties Viewer", "Inspect MIME, size & SHA-256", ToolCategory.FILES, Icons.Rounded.Info),
        ToolItem("file_recent", "Recent Files", "Recently accessed items", ToolCategory.FILES, Icons.Rounded.History),

        // 6. AUDIO TOOLS (10)
        ToolItem("aud_recorder", "Voice Recorder", "Record high-quality audio", ToolCategory.AUDIO, Icons.Rounded.Mic),
        ToolItem("aud_player", "Audio Player", "Media3 player with waveform", ToolCategory.AUDIO, Icons.Rounded.PlayCircle),
        ToolItem("aud_cutter", "Audio Cutter", "Cut segment from audio", ToolCategory.AUDIO, Icons.Rounded.ContentCut),
        ToolItem("aud_trimmer", "Audio Trimmer", "Trim start & end points", ToolCategory.AUDIO, Icons.Rounded.GraphicEq),
        ToolItem("aud_merger", "Audio Merger", "Join multiple audio tracks", ToolCategory.AUDIO, Icons.Rounded.LibraryMusic),
        ToolItem("aud_converter", "Audio Converter", "Convert to M4A, WAV, OGG", ToolCategory.AUDIO, Icons.Rounded.SyncAlt),
        ToolItem("aud_compressor", "Audio Compressor", "Reduce audio bitrate/size", ToolCategory.AUDIO, Icons.Rounded.Compress),
        ToolItem("aud_ringtone", "Ringtone Maker", "Trim & export ringtone", ToolCategory.AUDIO, Icons.Rounded.NotificationsActive),
        ToolItem("aud_tts", "Text to Speech", "Save spoken text to WAV", ToolCategory.AUDIO, Icons.Rounded.RecordVoiceOver),
        ToolItem("aud_speed", "Audio Speed Changer", "Adjust playback tempo", ToolCategory.AUDIO, Icons.Rounded.Speed),

        // 7. VIDEO TOOLS (10)
        ToolItem("vid_player", "Video Player", "Media3 player with controls", ToolCategory.VIDEO, Icons.Rounded.SmartDisplay),
        ToolItem("vid_cutter", "Video Cutter", "Cut clips from video", ToolCategory.VIDEO, Icons.Rounded.ContentCut),
        ToolItem("vid_trimmer", "Video Trimmer", "Trim video timeline", ToolCategory.VIDEO, Icons.Rounded.MovieCreation),
        ToolItem("vid_to_mp3", "Video to Audio", "Extract audio track", ToolCategory.VIDEO, Icons.Rounded.Audiotrack),
        ToolItem("vid_compressor", "Video Compressor", "Shrink video file size", ToolCategory.VIDEO, Icons.Rounded.Compress),
        ToolItem("vid_to_gif", "Video to GIF", "Convert clip to animated GIF", ToolCategory.VIDEO, Icons.Rounded.Gif),
        ToolItem("vid_info", "Video Information", "Inspect codec, FPS & bitrate", ToolCategory.VIDEO, Icons.Rounded.Info),
        ToolItem("vid_frame", "Video Frame Extractor", "Save high-res video frames", ToolCategory.VIDEO, Icons.Rounded.BurstMode),
        ToolItem("vid_resolution", "Video Resolution Converter", "Scale to 1080p, 720p, 480p", ToolCategory.VIDEO, Icons.Rounded.AspectRatio),
        ToolItem("vid_audio_extract", "Audio Extractor", "Save raw audio stream", ToolCategory.VIDEO, Icons.Rounded.MusicNote),
        
        // 8. CALCULATOR, MATHEMATICS & DAILY UTILITIES (9)
        ToolItem("util_basic_calc", "Basic Calculator", "Standard arithmetic calculator", ToolCategory.UTILITIES, Icons.Rounded.Calculate),
        ToolItem("util_sci_calc", "Scientific Calculator", "Trig, log, power & roots", ToolCategory.UTILITIES, Icons.Rounded.Functions),
        ToolItem("util_age_calc", "Age Calculator", "Exact age & birthday countdown", ToolCategory.UTILITIES, Icons.Rounded.Cake),
        ToolItem("util_percent_calc", "Percentage Calculator", "Discounts, GST & % change", ToolCategory.UTILITIES, Icons.Rounded.Percent),
        ToolItem("util_date_diff", "Date Difference", "Days, weeks & weekdays between dates", ToolCategory.UTILITIES, Icons.Rounded.DateRange),
        ToolItem("util_dictionary", "Dictionary", "Definitions, phonetics & examples", ToolCategory.UTILITIES, Icons.Rounded.MenuBook),
        ToolItem("util_translator", "Translator", "Translate across 11 languages", ToolCategory.UTILITIES, Icons.Rounded.Translate),
        ToolItem("util_todo", "To-Do List", "Persistent task & priority manager", ToolCategory.UTILITIES, Icons.Rounded.Checklist),
        ToolItem("util_password", "Password Generator", "Cryptographic secure passwords", ToolCategory.UTILITIES, Icons.Rounded.Password)
    )

    fun byId(id: String): ToolItem? = allTools.firstOrNull { it.id == id }
    fun byCategory(category: ToolCategory): List<ToolItem> = allTools.filter { it.category == category }
}
