"""Make Baileys say which contacts are in the phone's address book, so Lumi can tell them from people you only chatted with.

Baileys turns every address book entry from the app state sync into contacts.upsert. The history sync also gives a name
to every chat, saved or not, so a name alone doesn't make someone a contact. A deleted contact arrives as a REMOVE, which
Baileys passes on like any other change. This patch:
  - marks address book entries with addressBook: 'saved' or 'removed' and addressBookId (engine/audience.mjs reads them)
  - passes on a deleted contact even when WhatsApp sends the REMOVE without the contact's details
  - makes resyncAppState return which collections finished, so Lumi knows when it has the whole address book

Run it on the engine folder before packing. Running it again changes nothing, and it stops the build if Baileys no longer
has the code it expects.

  python -I tools/patch_baileys.py engine
"""
import pathlib, sys

LIB = pathlib.Path(sys.argv[1]) / 'node_modules/baileys/lib'
REMOVED = 'syncAction.operation === proto.SyncdMutation.SyncdOperation.REMOVE'
STATE = REMOVED + " ? 'removed' : 'saved'"

EDITS = {
    'Utils/chat-utils.js': [
        ("    const { syncAction: { value: action }, index: [type, id, msgId, fromMe] } = syncAction;\n",
         "    const { syncAction: { value: action }, index: [type, id, msgId, fromMe] } = syncAction;\n"
         "    // lumi: a contact deleted from the address book. It can come without the contact's details, the index names it.\n"
         "    if ((type === 'contact' || type === 'lid_contact') && id && " + REMOVED + " && !action?.contactAction && !action?.lidContactAction) {\n"
         "        ev.emit('contacts.upsert', [{ id, addressBook: 'removed', addressBookId: id }]);\n"
         "        return;\n"
         "    }\n"),
        ("        const results = processContactAction(action.contactAction, id, logger);\n"
         "        emitSyncActionResults(ev, results);",
         "        const results = processContactAction(action.contactAction, id, logger);\n"
         "        // lumi: say that this is an address book entry, or one that was deleted\n"
         "        for (const r of results) if (r.event === 'contacts.upsert')\n"
         "            for (const c of r.data) { c.addressBook = " + STATE + "; c.addressBookId = id; }\n"
         "        emitSyncActionResults(ev, results);"),
        ("                lid: id,\n"
         "                phoneNumber: undefined\n"
         "            }\n"
         "        ]);",
         "                lid: id,\n"
         "                phoneNumber: undefined,\n"
         "                addressBook: " + STATE + ", // lumi: say that this is an address book entry\n"
         "                addressBookId: id\n"
         "            }\n"
         "        ]);"),
    ],
    'Socket/chats.js': [
        ("    const resyncAppState = ev.createBufferedFunction(async (collections, isInitialSync) => {\n"
         "        const connection = appStateConnection;\n"
         "        for (const name of new Set(collections)) {\n"
         "            if (!isAppStateConnectionActive(connection))\n"
         "                return;\n"
         "            await appStatePatchMutex.mutex(name, () => syncAppStateCollection(name, isInitialSync, connection));\n"
         "        }\n"
         "    });\n",
         "    const resyncAppState = ev.createBufferedFunction(async (collections, isInitialSync) => {\n"
         "        const connection = appStateConnection;\n"
         "        const done = {}; // lumi: which collections finished\n"
         "        for (const name of new Set(collections)) {\n"
         "            if (!isAppStateConnectionActive(connection))\n"
         "                return done;\n"
         "            done[name] = !!(await appStatePatchMutex.mutex(name, () => syncAppStateCollection(name, isInitialSync, connection)));\n"
         "        }\n"
         "        return done;\n"
         "    });\n"),
    ],
}

for name, edits in EDITS.items():
    f = LIB / name
    s = f.read_bytes().decode('utf-8')
    if all(s.count(new) == 1 for _, new in edits):
        print(name, 'already patched')
        continue
    for old, new in edits:
        n = s.count(old)
        if n != 1:
            sys.exit('patch_baileys: expected the code once in %s, found it %d times. Check the Baileys update.' % (f, n))
        s = s.replace(old, new)
    f.write_bytes(s.encode('utf-8'))
    print(name, 'patched')
