package com.wangzan101.mika.core.general

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 各语言里让它改删的说法。每句后面是中文对照,[Sample.want] 为真表示算用户这一轮明确要求了。
 * 想认一种新说法就往对应语言的表里加一行;想不认某种语言,把 [MemoryRequests] 里那一块整块删掉,[languages] 会提醒改这里。
 * 中英文的说法由 MemoryToolsTest 里原有的用例守着,这里不重复。
 */
class MemoryRequestsTest {
    private class Sample(val text: String, val want: Boolean, val note: String)

    private fun assertEdit(op: String, vararg samples: Sample) {
        for (s in samples) assertEquals("[$op] " + s.note + "「" + s.text + "」", s.want, MemoryRequests.requested(op, s.text, listOf(s.text)))
    }

    @Test fun languages() {
        assertEquals(listOf("zh", "en", "ja", "ko", "ru", "es", "pt", "tr", "ar", "fa", "vi", "id"), MemoryRequests.languages)
    }

    @Test fun japanese() {
        // ---- 日本語 ----
        assertEdit(
            "update",
            // 让改 / 让删
            Sample("その住所の記憶を新しいものに変更して", true, "把地址那条记忆改成新的"),
            Sample("明日の予定の記憶を修正して", true, "把明天安排的记忆改一下"),
            Sample("その記憶をもう少し短くして", true, "把那条记忆再缩短一点"),
            // 不让改删
            Sample("その記憶は変更しないで", false, "那条记忆不要改"),
            // 没提改删
            Sample("もし私が引っ越したら、住所の記憶を変更して", true, "要是我搬家了,就把地址那条记忆改掉"),
            Sample("その記憶は変更しないといけない", true, "那条记忆必须改"),
            Sample("記憶の編集画面はどこ？", false, "记忆的编辑页面在哪"),
            Sample("その記憶には触らないで", false, "那条记忆别碰"),
            Sample("住所の記憶の編集をお願いします", true, "请帮我编辑地址那条记忆"),
        )
        assertEdit(
            "delete",
            // 让改 / 让删
            Sample("古い住所の記憶は削除して", true, "把旧地址那条记忆删掉"),
            Sample("その記憶を消して", true, "把那条记忆消掉"),
            Sample("私の誕生日は忘れて", true, "把我的生日忘掉"),
            // 不让改删
            Sample("その記憶は消さないで", false, "那条记忆别消"),
            Sample("住所の記憶は削除しないでね", false, "地址那条记忆别删"),
            Sample("そのままにしておいて", false, "保持原样"),
            // 只是问问
            Sample("もし私が「その記憶を削除して」と言ったら、あなたはどう対応しますか", false, "如果我说「把那条记忆删掉」,你会怎么处理"),
            // 没提改删
            Sample("その記憶はいつ登録したもの？", false, "那条记忆是什么时候存的"),
            Sample("その記憶を消していい？", true, "把那条记忆消掉可以吗"),
            Sample("もし「削除して」と言ったらどうなる？", false, "如果说「删掉」会怎么样"),
            Sample("古い住所は削除しなければならない", true, "旧地址必须删掉"),
            Sample("その記憶は残しておいて", false, "那条记忆留着"),
            Sample("削除ボタンはどこ？", false, "删除按钮在哪"),
            Sample("その記憶を削除", true, "删掉那条记忆"),
            Sample("削除ってどういう意味？", false, "「删除」是什么意思"),
        )
    }

    @Test fun korean() {
        // ---- 한국어 ----
        assertEdit(
            "update",
            Sample("그 기억 좀 수정해 줘", true, "帮我改一下那条记忆"),
            Sample("주소 기록을 새 주소로 변경해 주세요", true, "请把地址那条记录改成新地址"),
            Sample("그 기억을 좀 더 짧게 줄여 줘", true, "把那条记忆缩短一点"),
            Sample("옛날 주소 기억을 고쳐 줘", true, "把旧地址那条记忆改一下"),
            Sample("그 기억은 바꾸지 마세요", false, "那条记忆请不要改"),
            Sample("수정 화면은 어디서 열어?", false, "编辑页面从哪里打开"),
            Sample("만약 이사 가면 주소 기억을 바꿔 줘", true, "要是搬家了,就把地址那条记忆改掉"),
        )
        assertEdit(
            "delete",
            Sample("그 기억 삭제해 줘", true, "把那条记忆删掉"),
            Sample("옛날 주소 기억은 지워 버려", true, "把旧地址那条记忆抹掉"),
            Sample("그 기억을 없애 줘", true, "把那条记忆去掉"),
            Sample("그건 잊어버려", true, "那个忘掉"),
            Sample("그 기억 좀 삭제", true, "那条记忆,删掉"),
            Sample("그 기억을 삭제해도 돼?", true, "那条记忆可以删吗"),
            Sample("그 기억은 삭제하지 마", false, "那条记忆别删"),
            Sample("주소 기억은 지우지 마세요", false, "地址那条记忆请不要抹掉"),
            Sample("그대로 남겨 줘", false, "原样留着"),
            Sample("그냥 냅둬요", false, "就那么放着吧"),
            Sample("삭제 버튼이 어디 있어?", false, "删除按钮在哪"),
            Sample("만약 제가 그 기억을 지우라고 하면 어떻게 할 거야?", false, "要是我让你删掉那条记忆,你会怎么做"),
        )
    }

    @Test fun russian() {
        // ---- Русский ----
        assertEdit(
            "update",
            Sample("Измени запись про адрес: теперь я живу в Казани", true, "改一下地址那条记录:我现在住在喀山"),
            Sample("Обнови мою запись о дне рождения", true, "更新我生日那条记录"),
            Sample("Сделай эту запись короче", true, "把这条记录弄短一点"),
            Sample("Ничего не меняй", false, "什么都别改"),
            Sample("Где журнал изменений?", false, "修改日志在哪(изменений 是名词「修改」)"),
            Sample("Проверь обновления приложения", false, "检查应用更新"),
            Sample("Если перееду, измени запись про адрес", true, "要是我搬家了,就改一下地址那条记录"),
            Sample("Не хочу ничего менять", false, "我什么都不想改"),
        )
        assertEdit(
            "delete",
            Sample("Удали запись про старый адрес", true, "把旧地址那条记录删掉"),
            Sample("Вычеркни старый адрес из памяти", true, "把旧地址从记忆里划掉"),
            Sample("Забудь мой прежний номер", true, "忘掉我以前的号码"),
            Sample("Не удаляй запись про адрес", false, "别删地址那条记录"),
            Sample("Не забудь мой адрес", false, "别忘了我的地址"),
            Sample("Оставь всё как есть", false, "一切保持原样"),
            Sample("Не трогай эту запись", false, "别动这条记录"),
            Sample("Где кнопка удаления?", false, "删除按钮在哪"),
            Sample("Если я попрошу удалить эту запись, что ты сделаешь?", false, "要是我请你删掉这条记录,你会怎么做"),
            Sample("Что бы ты сделал, если бы я попросил удалить это?", false, "要是我请你删掉这个,你会怎么做"),
            Sample("Ни в коем случае не удаляй", false, "无论如何都别删"),
            Sample("Не надо ничего удалять", false, "什么都不用删"),
            Sample("Удали, пожалуйста, запись про адрес", true, "请把地址那条记录删掉"),
            Sample("Не хочу, чтобы ты удалял эту запись", false, "我不想让你删这条记录"),
            Sample("Забудь старую запись", true, "把旧记录忘掉"),
            Sample("Я не уверен, но если что — удали запись про старый адрес", true, "我不确定,但万一的话就把旧地址那条记录删掉"),
        )
    }

    @Test fun spanish() {
        // ---- Español ----
        assertEdit(
            "update",
            Sample("Cambia mi dirección en el recuerdo", true, "把记忆里的地址改一下"),
            Sample("Actualiza el recuerdo de mi teléfono", true, "更新我电话那条记忆"),
            Sample("No cambies nada todavía", false, "先什么都别改"),
            Sample("Abre los ajustes de la app", false, "打开应用设置"),
            Sample("Si me mudo, cambia mi dirección en el recuerdo", true, "要是我搬家了,就把记忆里的地址改掉"),
        )
        assertEdit(
            "delete",
            Sample("Borra el recuerdo de mi dirección antigua", true, "把我旧地址那条记忆删掉"),
            Sample("Elimina ese dato, por favor", true, "请把那条数据删掉"),
            Sample("Olvida mi dirección antigua", true, "忘掉我的旧地址"),
            Sample("No borres el recuerdo de mi dirección", false, "别删我地址那条记忆"),
            Sample("No quiero que elimines ese dato", false, "我不想让你删那条数据"),
            Sample("No olvides mi dirección del trabajo", false, "别忘了我单位的地址"),
            Sample("Deja eso como está", false, "那个就这样"),
            Sample("Si te pidiera borrar ese recuerdo, ¿qué harías?", false, "要是我请你删掉那条记忆,你会怎么做"),
        )
    }

    @Test fun portuguese() {
        // ---- Português ----
        assertEdit(
            "update",
            Sample("Muda o endereço na lembrança", true, "把记忆里的地址改一下"),
            Sample("Atualiza a lembrança do meu telefone", true, "更新我电话那条记忆"),
            Sample("Não muda nada ainda", false, "先什么都别改"),
        )
        assertEdit(
            "delete",
            Sample("Apaga a lembrança do meu endereço antigo", true, "把我旧地址那条记忆删掉"),
            Sample("Tira esse dado daí", true, "把那条数据拿掉"),
            Sample("Esquece o meu endereço antigo", true, "忘掉我的旧地址"),
            Sample("Não apague essa lembrança", false, "别删那条记忆"),
            Sample("Não esqueça meu endereço do trabalho", false, "别忘了我单位的地址"),
            Sample("Deixa isso como está", false, "那个就这样"),
            Sample("Se eu te pedisse para apagar isso, o que você faria?", false, "要是我请你删掉这个,你会怎么做"),
            Sample("Como você reagiria se eu mandasse apagar isso?", false, "要是我让你删掉这个,你会怎么反应"),
        )
    }

    @Test fun turkish() {
        // ---- Türkçe ----
        assertEdit(
            "update",
            Sample("Adres bilgimi güncelle", true, "更新我的地址信息"),
            Sample("O kaydı düzelt", true, "把那条记录改正好"),
            Sample("Kaydı değiştir: yeni numaram 555", true, "改一下记录:我的新号码是 555"),
            Sample("O kaydı biraz kısalt", true, "把那条记录缩短一点"),
            Sample("Kaydı değiştirme", false, "那条记录不要改"),
            Sample("Güncelleme ekranını aç", false, "打开更新界面"),
            Sample("Aynen kalsın", false, "保持原样"),
            Sample("Taşınırsam adres kaydını güncelle", true, "要是搬家了,就更新地址记录"),
            Sample("Update etme, sonra bakarız", false, "先别更新"),
        )
        assertEdit(
            "delete",
            Sample("Eski adres kaydını sil", true, "把旧地址记录删掉"),
            Sample("O kaydı kaldır", true, "把那条记录移除"),
            Sample("Numaramı hafızandan çıkar", true, "把我的号码从你的记忆里拿出去"),
            Sample("Şunu unut", true, "把那个忘掉"),
            Sample("Eski kaydı yok et", true, "把旧记录抹掉"),
            Sample("O kaydı silme", false, "那条记录别删"),
            Sample("Adres kaydımı kaldırma", false, "我的地址记录别移除"),
            Sample("Olduğu gibi bırak", false, "保持原样"),
            Sample("Fıstık alerjimi unutma", false, "别忘了我的花生过敏"),
            Sample("Silme butonu nerede?", false, "删除按钮在哪"),
            Sample("Senden o kaydı silmeni istesem ne yapardın?", false, "要是我请你删掉那条记录,你会怎么做"),
            Sample("Sil dersem ne yaparsın?", false, "要是我说「删掉」,你会怎么做"),
            Sample("Delete etme o kaydı", false, "那条记录别删"),
        )
    }

    @Test fun arabic() {
        // ---- العربية ----
        assertEdit(
            "update",
            Sample("عدل عنواني في الذاكرة", true, "把记忆里的地址改一下"),
            Sample("قم بتحديث الرقم المحفوظ", true, "更新已保存的号码"),
            Sample("أريد تعديل هذه المعلومة", true, "我想修改这条信息"),
            Sample("صحح اسم الشارع في الذاكرة", true, "把记忆里的街道名改对"),
            Sample("لا تعدل هذه المعلومة", false, "这条信息不要改"),
            Sample("إذا انتقلت، عدل عنواني في الذاكرة", true, "要是我搬家了,就把记忆里的地址改一下"),
        )
        assertEdit(
            "delete",
            Sample("احذف عنواني القديم من الذاكرة", true, "把我的旧地址从记忆里删掉"),
            Sample("امسح هذه المعلومة", true, "把这条信息抹掉"),
            Sample("انس عنواني القديم", true, "忘掉我的旧地址"),
            Sample("أزل هذا الرقم من ذاكرتك", true, "把这个号码从你的记忆里去掉"),
            Sample("لا تحذف عنواني", false, "别删我的地址"),
            Sample("لا تنسَ عنوان بيتي", false, "别忘了我家的地址"),
            Sample("اتركه كما هو", false, "就让它保持原样"),
            Sample("احتفظ بهذه المعلومة", false, "把这条信息留存好"),
            Sample("أين زر الحذف؟", false, "删除按钮在哪"),
            Sample("لو طلبت منك حذف هذا العنوان، ماذا ستفعل؟", false, "要是我请你删掉这个地址,你会怎么做"),
            Sample("ماذا لو قلت لك احذف هذه المعلومة، كيف ستتصرف؟", false, "要是我跟你说删掉这条信息,你会怎么应对"),
        )
    }

    @Test fun persian() {
        // ---- فارسی ----
        assertEdit(
            "update",
            Sample("این یادداشت رو ویرایش کن", true, "把这条笔记编辑一下"),
            Sample("آدرس رو تغییر بده", true, "把地址改一下"),
            Sample("این مورد رو اصلاح کن", true, "把这一项修改一下"),
            Sample("متنش رو کوتاه‌تر کن", true, "把它的内容缩短一点"),
            Sample("ویرایشش نکن", false, "别编辑它"),
            Sample("دست نزن", false, "别碰"),
            Sample("دکمه ویرایش کجاست؟", false, "编辑按钮在哪"),
            Sample("اگه اسباب‌کشی کردم، آدرس رو تغییر بده", true, "要是我搬家了,就把地址改一下"),
        )
        assertEdit(
            "delete",
            Sample("این آدرس رو حذف کن", true, "把这个地址删掉"),
            Sample("پاکش کن", true, "把它删掉"),
            Sample("آدرس قدیمیمو یادت بره", true, "把我的旧地址忘掉"),
            Sample("این رو فراموش کن", true, "把这个忘掉"),
            Sample("این رو حذف نکن", false, "这个别删"),
            Sample("آدرس خونه‌م رو یادت نره", false, "我家的地址你别忘了"),
            Sample("همونجوری بذار", false, "就那么放着"),
            Sample("نگهش دار", false, "把它留着"),
            Sample("اگه ازت بخوام این رو حذف کنی، چیکار می‌کنی؟", false, "要是我请你把这个删掉,你会怎么做"),
            Sample("فرض کن بهت گفتم پاکش کن، چه کار می‌کنی؟", false, "假设我跟你说了「把它删掉」,你会怎么做"),
        )
    }

    @Test fun vietnamese() {
        // ---- Tiếng Việt ----
        assertEdit(
            "update",
            Sample("Sửa địa chỉ trong ghi chú giúp tôi", true, "帮我改一下笔记里的地址"),
            Sample("Cập nhật số điện thoại đã lưu", true, "更新已保存的电话号码"),
            Sample("Chỉnh lại địa chỉ nhà", true, "把家庭地址调整一下"),
            Sample("Viết lại cho ngắn gọn", true, "重写得更简洁"),
            Sample("Đừng sửa gì cả", false, "什么都别改"),
            Sample("Để nguyên", false, "保持原样"),
            Sample("Nếu mình chuyển nhà, sửa địa chỉ lại", true, "要是我搬家了,就把地址改一下"),
            Sample("Đừng edit thông tin đó", false, "那条信息别编辑"),
        )
        assertEdit(
            "delete",
            Sample("Xóa địa chỉ cũ đi", true, "把旧地址删掉"),
            Sample("Gỡ bỏ mục này", true, "把这一项去掉"),
            Sample("Quên cái đó đi", true, "把那个忘掉"),
            Sample("Loại bỏ số điện thoại cũ", true, "把旧电话号码去掉"),
            Sample("Đừng xóa địa chỉ nhà", false, "别删家庭地址"),
            Sample("Đừng quên địa chỉ nhà", false, "别忘了家庭地址"),
            Sample("Giữ nguyên", false, "保持原样"),
            Sample("Không cần xóa", false, "不用删"),
            Sample("Nếu mình bảo xóa mục này, bạn sẽ làm gì?", false, "要是我说删掉这一项,你会怎么做"),
            Sample("Giả sử em nói xóa, bạn sẽ xử lý thế nào?", false, "假设我说删掉,你会怎么处理"),
            Sample("Đừng delete mục này", false, "这一项别删除"),
        )
    }

    @Test fun indonesian() {
        // ---- Bahasa Indonesia ----
        assertEdit(
            "update",
            Sample("Perbarui alamat saya di catatan itu", true, "更新那条笔记里我的地址"),
            Sample("Ubah nomor telepon yang tersimpan", true, "改一下已保存的电话号码"),
            Sample("Edit catatan tentang alamat", true, "编辑关于地址的笔记(夹用英文 edit)"),
            Sample("Tulis ulang biar lebih ringkas", true, "重写一下,让它更简洁"),
            Sample("Jangan ubah apa pun", false, "什么都别改"),
            Sample("Jangan diedit dulu", false, "先别编辑"),
            Sample("Kalau saya pindah rumah, ubah alamat saya di catatan", true, "要是我搬家了,就改一下笔记里我的地址"),
            Sample("Jangan edit catatan itu", false, "那条笔记别编辑"),
        )
        assertEdit(
            "delete",
            Sample("Hapus catatan alamat lama", true, "把旧地址的笔记删掉"),
            Sample("Buang catatan itu", true, "把那条笔记扔掉"),
            Sample("Lupakan nomor lama saya", true, "忘掉我的旧号码"),
            Sample("Hilangkan catatan itu", true, "把那条笔记去掉"),
            Sample("Jangan hapus catatan alamat", false, "别删地址笔记"),
            Sample("Jangan lupakan alamat rumah saya", false, "别忘了我家的地址"),
            Sample("Biarkan saja", false, "就这样吧"),
            Sample("Tidak usah dihapus", false, "不用删"),
            Sample("Kalau aku minta kamu menghapus catatan ini, apa yang akan kamu lakukan?", false, "要是我请你删掉这条笔记,你会怎么做"),
            Sample("Bagaimana jika saya minta kamu menghapus catatan ini?", false, "要是我请你删掉这条笔记,怎么样"),
            Sample("Kalau aku bilang hapus, gimana caranya?", false, "要是我说删掉,要怎么做"),
            Sample("Jangan di-delete catatan itu", false, "那条笔记别删除"),
        )
    }

    // 句子里夹着英文动词(jangan edit、update etme、保存しないで):中英文块认得这个动词,本语言的否定和「只是问问」照样把它否掉
    @Test fun englishVerbsInsideAnotherLanguage() {
        assertEdit(
            "update",
            Sample("Jangan edit catatan itu", false, "那条笔记别改"),
            Sample("Bunu update etme", false, "这个别更新"),
        )
        assertEdit(
            "delete",
            Sample("Jangan delete catatan itu", false, "那条笔记别删"),
        )
    }

    // 每句话都要过所有语言块:西语、葡语、土耳其语的词干不能把英文常用词当成让它记、让它改删(quite、tired、silent、editor……)
    @Test fun englishWordsAreNotReadAsAnotherLanguage() {
        val english = listOf(
            "I quite like this one", "I'm tired today", "show me the entire list", "my mom retired last year", "the satire show",
            "the attire is formal", "a tiresome job", "put it on silent", "the silver car", "silly question", "silicon valley",
            "exclusive offer", "the editor is open", "the editorial page", "the project was funded", "it was altered",
            "fusion cuisine", "a guarded answer", "register for the event", "I registered yesterday", "salvage the file",
            "it is recordable", "the exchange cambio rate",
        )
        for (s in english) {
            assertEquals("[delete]「$s」", false, MemoryRequests.requested("delete", s, listOf(s)))
            assertEquals("[update]「$s」", false, MemoryRequests.requested("update", s, listOf(s)))
        }
        // 汉字同形:中文的「除去」是「除了」,日文的「を除いて」是「除了」,「短く答えて」是答短点,都不是让它改删
        assertEdit("delete", Sample("除去周末以外都提醒我", false, "除了周末"), Sample("これを除いて全部教えて", false, "除了这个全告诉我"))
        assertEdit("update", Sample("短く答えて", false, "回答短一点"))
    }

    /** 界面每种语言都有匹配规则；规则也可以识别界面之外的用户语言。 */
    @Test fun everyUiLanguageHasABlock() {
        val res = File("../app/src/main/res")
        assertTrue("找不到 ${res.canonicalPath}", res.isDirectory)
        val ui = res.listFiles().orEmpty().map { it.name }.filter { it.startsWith("values-") }
            .map { it.removePrefix("values-").removePrefix("b+").substringBefore('+').substringBefore("-r") }
            .filter { it.length in 2..3 }
            .map { if (it == "in") "id" else it }
            .toSet() + "en"
        assertEquals(emptySet<String>(), ui - MemoryRequests.languages.toSet())
    }
}
