package com.lookup.dictionary.data.remote

data class ReaderDictPack(
    val id: String,
    val languageName: String,
    val approxSize: String,
    val downloadUrl: String
)

object ReaderDictCatalog {

    private const val BASE = "https://www.reader-dict.com/file"

    val packs: List<ReaderDictPack> = listOf(
        ReaderDictPack("rd_en", "English", "67.7 MB", "$BASE/en/dicthtml-en-en.zip?tolino=1"),
        ReaderDictPack("rd_fr", "French", "43.7 MB", "$BASE/fr/dicthtml-fr-fr.zip?tolino=1"),
        ReaderDictPack("rd_es", "Spanish", "15.9 MB", "$BASE/es/dicthtml-es-es.zip?tolino=1"),
        ReaderDictPack("rd_de", "German", "21.2 MB", "$BASE/de/dicthtml-de-de.zip?tolino=1"),
        ReaderDictPack("rd_it", "Italian", "10.7 MB", "$BASE/it/dicthtml-it-it.zip?tolino=1"),
        ReaderDictPack("rd_pt", "Portuguese", "8.3 MB", "$BASE/pt/dicthtml-pt-pt.zip?tolino=1"),
        ReaderDictPack("rd_ru", "Russian", "55.3 MB", "$BASE/ru/dicthtml-ru-ru.zip?tolino=1"),
        ReaderDictPack("rd_zh", "Chinese", "45.4 MB", "$BASE/zh/dicthtml-zh-zh.zip?tolino=1"),
        ReaderDictPack("rd_ja", "Japanese", "18.9 MB", "$BASE/ja/dicthtml-ja-ja.zip?tolino=1"),
        ReaderDictPack("rd_el", "Greek", "16.7 MB", "$BASE/el/dicthtml-el-el.zip?tolino=1"),
        ReaderDictPack("rd_sv", "Swedish", "7.7 MB", "$BASE/sv/dicthtml-sv-sv.zip?tolino=1"),
        ReaderDictPack("rd_ro", "Romanian", "7.5 MB", "$BASE/ro/dicthtml-ro-ro.zip?tolino=1"),
        ReaderDictPack("rd_lt", "Lithuanian", "3.1 MB", "$BASE/lt/dicthtml-lt-lt.zip?tolino=1"),
        ReaderDictPack("rd_no", "Norwegian", "1.4 MB", "$BASE/no/dicthtml-no-no.zip?tolino=1"),
        ReaderDictPack("rd_eo", "Esperanto", "2.2 MB", "$BASE/eo/dicthtml-eo-eo.zip?tolino=1")
    )
}
