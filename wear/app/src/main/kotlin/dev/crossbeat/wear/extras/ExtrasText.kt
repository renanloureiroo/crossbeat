package dev.crossbeat.wear.extras

/**
 * UI strings of the extras (pt-BR). Kept here until they move to res/values/strings.xml
 * (see the list in the spec 005 hand-off).
 */
internal object ExtrasText {
    const val OUT_OF_RANGE = "iPhone fora de alcance"
    const val NEEDS_UPDATE = "Atualize o app do iPhone"
    const val SEND_FAILED = "Não foi possível falar com o iPhone"

    // Find phone / find watch
    const val FIND_PHONE_TITLE = "Buscar iPhone"
    const val FIND_PHONE_ACTION = "Buscar iPhone"
    const val FIND_PHONE_STOP = "Parar"
    const val FIND_PHONE_RINGING = "O iPhone está tocando"
    const val FIND_WATCH_CHANNEL = "Buscar relógio"
    const val FIND_WATCH_TITLE = "Buscando o relógio"
    const val FIND_WATCH_BODY = "O iPhone está procurando este relógio"
    const val FIND_WATCH_STOP = "Parar"

    // App filter
    const val APPS_TITLE = "Apps"
    const val APPS_EMPTY = "Nenhum app ainda. Os apps aparecem aqui quando mandam notificações."
    const val APPS_ALLOWED = "Notificações ativas"
    const val APPS_MUTED = "Silenciado"
    const val APPS_SYNC_LATER = "As mudanças valem no relógio e vão para o iPhone depois."

    // Camera
    const val CAMERA_TITLE = "Câmera"
    const val CAMERA_OPEN_APP = "Abra o Crossbeat no iPhone"
    const val CAMERA_RETRY = "Tentar de novo"
    const val CAMERA_WAITING = "Abrindo a câmera…"
    const val CAMERA_SHUTTER = "Tirar foto"
    const val CAMERA_SWITCH = "Trocar câmera"
    const val CAMERA_TIMER = "Timer"
    const val CAMERA_TIMER_OFF = "Sem timer"
    const val CAMERA_FRONT = "Câmera frontal"
    const val CAMERA_BACK = "Câmera traseira"
    const val CAMERA_SAVED = "Foto salva"
    const val CAMERA_FAILED = "A foto falhou"
    const val CAMERA_NOT_AUTHORIZED = "Permita a câmera no iPhone"
    const val CAMERA_THUMBNAIL = "Última foto"
    const val CAMERA_PREVIEW = "Visor da câmera"
    const val CAMERA_MODE_IPHONE = "iPhone"
    const val CAMERA_MODE_CROSSBEAT = "Crossbeat"
    const val CAMERA_MODE_IPHONE_DESC = "Câmera do iPhone"
    const val CAMERA_MODE_CROSSBEAT_DESC = "Câmera do Crossbeat"
    const val CAMERA_NATIVE_HINT = "Abra a Câmera no iPhone"
    const val CAMERA_NATIVE_SHUTTER = "Disparar"
    const val CAMERA_NATIVE_CANCEL = "Cancelar"
    const val CAMERA_NATIVE_VIDEO = "No modo vídeo, o mesmo botão inicia e para a gravação."
    const val CAMERA_NATIVE_NO_PREVIEW = "Sem preview: o iPhone não mostra o visor da Câmera a outros apps"
    const val CAMERA_SENT = "Comando enviado"
    const val CAMERA_REJECTED = "O iPhone não aceitou o comando"
    const val CAMERA_USE_CROSSBEAT = "Usar a câmera do Crossbeat"

    // Contacts
    const val CONTACTS_TITLE = "Contatos"
    const val CONTACTS_EMPTY = "Nenhum contato. Escolha um grupo no app do iPhone."
    const val CONTACTS_UPDATING = "Atualizando…"
    const val CONTACTS_CHECK_PHONE = "Veja o iPhone para ligar"
    const val CONTACTS_OK = "OK"

    // Complications
    const val COMPLICATION_IPHONE = "iPhone"
    const val COMPLICATION_BATTERY_DESC = "Bateria do iPhone"
    const val COMPLICATION_CHARGING = "carregando"
    const val LINK_CONNECTED = "Conectado"
    const val LINK_CONNECTING = "Conect…"
    const val LINK_DISCONNECTED = "Desconect."
    const val LINK_NOT_PAIRED = "Sem par"
    const val LINK_DESC_CONNECTED = "iPhone conectado"
    const val LINK_DESC_CONNECTING = "Conectando ao iPhone"
    const val LINK_DESC_DISCONNECTED = "iPhone desconectado"
    const val LINK_DESC_NOT_PAIRED = "Nenhum iPhone pareado"
}
