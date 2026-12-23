package com.jd.core.network

import com.jd.core.shared.ChaseCommand
import org.json.JSONObject

/** The `chase_command` settings message, Monitor -> Sensor (ISSUE-DEC22.7-O264 stage 2): `cmd` AUTO, ON or OFF. */
internal object ChaseCommandWire {
    const val TYPE = "chase_command"
    private const val COMMAND = "cmd"

    fun encode(targetId: String, command: ChaseCommand): JSONObject = JSONObject().apply {
        put("id", targetId)
        put("type", TYPE)
        put(COMMAND, command.name)
    }

    /** The command, or null for another type or an unknown command. */
    fun decode(data: JSONObject): ChaseCommand? =
        if (data.optString("type") == TYPE) parse(data.optString(COMMAND)) else null

    /** A command's wire name, also the rows' `chaseCmd`; null when it is none this version knows. */
    fun parse(name: String?): ChaseCommand? = ChaseCommand.entries.firstOrNull { it.name == name }
}
