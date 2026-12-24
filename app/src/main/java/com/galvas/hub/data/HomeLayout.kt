package com.galvas.hub.data

/** Ordem e visibilidade dos cards da tela inicial (o que você escolhe em "Arrumar"). */
data class HomeLayout(val order: List<String> = DEFAULT, val hidden: Set<String> = emptySet()) {
    val visible get() = order.filter { it !in hidden }

    fun move(from: Int, to: Int): HomeLayout =
        if (from !in order.indices || to !in order.indices || from == to) this
        else copy(order = order.toMutableList().apply { add(to, removeAt(from)) })

    fun toggle(id: String) = copy(hidden = if (id in hidden) hidden - id else hidden + id)

    fun save(s: Store) { s.putString("homeOrder", order.joinToString(",")); s.putString("homeHidden", hidden.joinToString(",")) }

    companion object {
        val DEFAULT = listOf("clima", "medidores", "sequencia", "musica", "agenda", "tarefas", "alarme", "navegacao", "galeria", "extras", "notebook", "backup", "versao", "tela")

        fun load(s: Store) = parse(s.getString("homeOrder", ""), s.getString("homeHidden", ""))

        /** Ignora cards que não existem mais; cards novos entram no fim. */
        fun parse(order: String, hidden: String): HomeLayout {
            val saved = order.split(',').filter { it in DEFAULT }.distinct()
            return HomeLayout(if (saved.isEmpty()) DEFAULT else saved + (DEFAULT - saved.toSet()), hidden.split(',').filter { it in DEFAULT }.toSet())
        }
    }
}
