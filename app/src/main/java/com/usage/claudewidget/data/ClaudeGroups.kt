package com.usage.claudewidget.data

import org.json.JSONArray

/**
 * Finds the groups that the user's Claude Code sessions have in Claude itself. Nothing public says
 * where claude.ai keeps them, so this doesn't rely on one place: it goes through what the page
 * loads and stores, and the account's Claude Code settings, for a list of named groups and for
 * sessions that point at them. Only when there is none does it go by the headings on the page. It
 * only reads.
 */
object ClaudeGroups {
    /** Pinned sessions show as a group of this name in Claude. */
    const val PINNED = "Pinned"

    /**
     * The groups in Claude's order, each with the addresses of its sessions. [detail] says in a few
     * marks what there was to go by, without any name or address, for when none came out.
     */
    data class Found(val groups: List<Pair<String, List<String>>>, val detail: String)

    val NONE = Found(emptyList(), "")

    /** The page's [[[name, [id, ...]], ...], detail]; anything odd is left out. */
    fun fromPage(raw: JSONArray?): Found = try {
        val list = raw!!.getJSONArray(0)
        val groups = (0 until list.length()).mapNotNull { i ->
            val name = ChannelLinks.cleanName(list.getJSONArray(i).getString(0))
            val ids = list.getJSONArray(i).getJSONArray(1)
            val urls = (0 until ids.length()).map { ids.getString(it) }.filter { ID.matches(it) }.map { "${Const.BASE}/code/$it" }.distinct()
            if (name.isEmpty() || urls.isEmpty()) null else name to urls
        }
        Found(groups, raw.getString(1).filter { it in ' '..'~' }.take(300))
    } catch (_: Exception) {
        NONE
    }

    private val ID = Regex("session_[A-Za-z0-9]+")

    /**
     * Goes in before the page's own scripts run. window.__aiGroups.note(value) then takes in any
     * JSON value, and look(org), called about once a second, reads what is stored; busy counts what is still on its way.
     */
    internal val listen = """
        (function () {
          if (location.hostname !== 'claude.ai' || window.__aiGroups) return;
          var NAMED = /group|folder|section/i, left = 300000;
          // sets: lists of [id, name]. of: session to the ids it points at. lists: group id to its sessions.
          var g = window.__aiGroups = { sets: [], of: {}, lists: {}, orders: [], pins: {}, keys: {}, local: 0, busy: 0, looks: 0, settings: '-' };
          var has = Object.prototype.hasOwnProperty;

          function session(s) {
            var m = typeof s === 'string' && s.length < 200 && /(?:^|[^A-Za-z0-9])(?:session|cse)_([A-Za-z0-9]{8,})$/.exec(s);
            return m ? 'session_' + m[1] : null;
          }
          function name(o) {
            var n = typeof o === 'string' ? o : o && (o.name || o.title || o.label || o.display_name);
            return typeof n === 'string' && n.trim() && n.length <= 80 ? n.trim() : null;
          }
          function idOf(o) { return o && (o.id || o.uuid || o.key || o.groupId || o.group_id); }
          function point(id, to) {
            var gid = typeof to === 'string' ? to : idOf(to);
            if (typeof gid !== 'string') return;
            (g.of[id] = g.of[id] || []).push(gid);
            if (typeof to === 'object' && name(to)) g.sets.push([[gid, name(to)]]);
          }
          function groups(v) {
            var out = [];
            if (Array.isArray(v)) v.forEach(function (o) {
              if (o && typeof o === 'object' && idOf(o) != null && name(o)) out.push([String(idOf(o)), name(o)]);
            });
            else Object.keys(v).forEach(function (k) { if (name(v[k])) out.push([k, name(v[k])]); });
            if (out.length && out.length < 500) g.sets.push(out);
          }
          function walk(o, key, depth) {
            if (typeof o === 'string') {
              // Stores are often kept as text inside of other data.
              if (o.length > 20 && /^\s*[\[{]/.test(o) && /session_|cse_|group|pinned/i.test(o)) {
                try { walk(JSON.parse(o), key, depth + 1); } catch (e) {}
              }
              return;
            }
            if (!o || typeof o !== 'object' || depth > 14 || --left < 0) return;
            var id = !Array.isArray(o) && (session(o.id) || session(o.uuid));
            if (id) {
              [o.group, o.group_id, o.groupId, o.custom_group, o.custom_group_id, o.customGroupId, o.section_id, o.folder_id, o.folder]
                .forEach(function (to) { if (to) point(id, to); });
              if (o.pinned === true || o.is_pinned === true || o.isPinned === true || o.pinned_at || o.pinnedAt) g.pins[id] = 1;
            }
            if (Array.isArray(o) && /pinned/i.test(key)) o.forEach(function (v) { var s = session(v) || v && session(v.id); if (s) g.pins[s] = 1; });
            Object.keys(o).slice(0, 5000).forEach(function (k) {
              var v = o[k], s = session(k);
              if (!Array.isArray(o) && /group|folder|section|assign|pin/i.test(k) && /^[A-Za-z_.-]{2,30}$/.test(k)) g.keys[k] = 1;
              if (/(^|:)local_/.test(k)) g.local++;
              if (s) {
                if (/pinned/i.test(key)) { if (v) g.pins[s] = 1; }
                else if (v && !Array.isArray(v)) point(s, v);
              }
              if (v && typeof v === 'object') {
                if (NAMED.test(k)) groups(v);
                if (Array.isArray(v) && v.length && v.length < 2000) {
                  var ids = v.map(function (x) { return session(x) || x && session(x.id); }).filter(Boolean);
                  if (ids.length) {
                    // A group that holds its own sessions, or a map from a group to them.
                    var own = !Array.isArray(o) && !id && name(o) && idOf(o) != null;
                    if (own) g.sets.push([[String(idOf(o)), name(o)]]);
                    var to = own ? String(idOf(o)) : k;
                    if (!has.call(g.lists, to)) g.lists[to] = ids;
                  } else if (v.length > 1 && v.every(function (x) { return typeof x === 'string'; })) g.orders.push(v);
                }
              }
              walk(v, k, depth + 1);
            });
          }
          g.note = function (value) { try { walk(value, '', 0); } catch (e) {} };

          // What the page itself keeps in this browser, and the account's settings for Claude Code.
          g.look = function (org) {
            g.looks++;
            function job(p) {
              g.busy++;
              p.then(function () { g.busy--; }, function () { g.busy--; });
            }
            // The page needs a moment to fill its own stores.
            if (g.looks === 4) try {
              for (var i = 0; i < localStorage.length; i++) {
                var k = localStorage.key(i), o = {};
                if (!/session|group|pinned|sidebar|store/i.test(k)) continue;
                o[k] = localStorage.getItem(k);
                g.note(o);
              }
            } catch (e) {}
            if (g.looks === 1 && /^[0-9a-f-]{36}$/i.test(org)) job(fetch('/api/claude_code/organizations/' + org + '/user_settings').then(function (r) {
              g.settings = r.status;
              return r.ok ? r.json().then(g.note) : null;
            }));
            if (g.looks === 4 && window.indexedDB && indexedDB.databases) job(indexedDB.databases().then(function (all) {
              // Opening one that isn't there would make it.
              if (!all.some(function (d) { return d.name === 'keyval-store'; })) return;
              return new Promise(function (done) {
                var ask = indexedDB.open('keyval-store');
                ask.onerror = ask.onblocked = done;
                ask.onsuccess = function () {
                  try {
                    var db = ask.result, stores = Array.prototype.slice.call(db.objectStoreNames);
                    if (!stores.length) { db.close(); return done(); }
                    var t = db.transaction(stores, 'readonly');
                    stores.forEach(function (n) {
                      t.objectStore(n).getAll().onsuccess = function (e) { e.target.result.forEach(g.note); };
                    });
                    t.oncomplete = t.onerror = t.onabort = function () { db.close(); done(); };
                  } catch (e) { done(); }
                };
              });
            }));
          };
        })();
    """.trimIndent()

    /** Reads what is stored, bit by bit; for each look at the page. */
    internal fun look(orgId: String?): String =
        "(window.__aiGroups && window.__aiGroups.look('${orgId.orEmpty().filter { it.isLetterOrDigit() || it == '-' }}'))"

    /** A function of the ids of the sessions, in the page's order. Gives what [fromPage] takes. */
    internal val read = """
        (function (ids) {
          var g = window.__aiGroups;
          if (!g) return [[], 'no reader'];
          var known = {}, pointed = {}, has = Object.prototype.hasOwnProperty;
          ids.forEach(function (id) { known[id] = 1; });
          Object.keys(g.of).forEach(function (id) { if (known[id]) g.of[id].forEach(function (to) { pointed[to] = 1; }); });
          Object.keys(g.lists).forEach(function (to) { if (g.lists[to].some(function (id) { return known[id]; })) pointed[to] = 1; });

          // Names count only for groups that a session is in, so other lists with "group" in their name do no harm.
          var names = {}, order = [];
          g.sets.slice().sort(function (a, b) { return b.length - a.length; }).forEach(function (set) {
            set.forEach(function (e) {
              if (has.call(pointed, e[0]) && !has.call(names, e[0])) { names[e[0]] = e[1]; order.push(e[0]); }
            });
          });
          g.orders.forEach(function (list) {
            var mine = list.filter(function (to) { return has.call(names, to); });
            if (mine.length > 1 && mine.length === order.length) order = mine;
          });

          var out = [], done = {};
          function add(name, list) {
            var mine = list.filter(function (id) { return known[id] && !done[id] && (done[id] = 1); });
            if (!mine.length) return;
            var there = out.filter(function (e) { return e[0] === name; })[0];
            if (there) there[1] = there[1].concat(mine); else out.push([name, mine]);
          }
          var pins = ids.filter(function (id) { return g.pins[id]; });
          add('$PINNED', pins);
          order.forEach(function (to) {
            var first = (has.call(g.lists, to) && g.lists[to]) || [];
            // Where both say something, what the session points at wins.
            add(names[to], first.filter(function (id) { return !g.of[id] || g.of[id].indexOf(to) >= 0; }).concat(ids.filter(function (id) {
              return g.of[id] && g.of[id].filter(function (x) { return has.call(names, x); })[0] === to;
            })));
          });

          var heads = 0;
          if (!order.length) {
            var seen = headings();
            heads = seen.length;
            // Named groups, unlike the ways to sort that Claude has of its own.
            var OWN = /^(today|yesterday|this |last |previous |past |older|earlier|\d|jan|feb|mar|apr|may |jun|jul|aug|sep|oct|nov|dec|needs? |waiting|working|running|ready|review|completed?|done|idle|active|archived|blocked|failed|in progress|cloud|remote|local environment)/i;
            var PLAIN = /^(ungrouped|recents?|sessions|all|all sessions|code|other|no group|pinned)$/i;
            var named = seen.filter(function (e) { return !PLAIN.test(e[0]); });
            if (named.length > 1 && !named.some(function (e) { return OWN.test(e[0]); })) seen.forEach(function (e) {
              if (!PLAIN.test(e[0])) add(e[0], e[1]);
              else if (/^pinned$/i.test(e[0])) add('$PINNED', e[1]);
            });
          }

          /** Text on the page with the session links that follow it, up to the next one. */
          function headings() {
            var texts = [], links = [];
            var walker = document.createTreeWalker(document.body, 5);
            for (var n = walker.nextNode(); n; n = walker.nextNode()) {
              if (n.nodeType === 1) {
                var m = n.tagName === 'A' && /^\/code\/(session_[A-Za-z0-9]+)\/?$/.exec(n.pathname || '');
                if (!m || !known[m[1]]) continue;
                links.push([m[1], texts]);
                texts = [];
              } else {
                var el = n.parentElement, a = el && el.closest('a'), t = (n.nodeValue || '').trim();
                if (!t || !el || el.closest('script,style,noscript,[hidden]')) continue;
                if (a && /^\/code\/session_/.test(a.pathname || '')) continue;
                // Before the first session only the text right above it can be a heading.
                if (!links.length) texts = [t]; else texts.push(t);
              }
            }
            // A heading is there once; what comes again, or tells a time, belongs to the rows.
            var times = {}, out = [];
            links.forEach(function (l) { l[1].forEach(function (t) { times['=' + t] = (times['=' + t] || 0) + 1; }); });
            links.forEach(function (l) {
              var head = l[1].filter(function (t) {
                return times['=' + t] === 1 && t.length <= 60 && /[^\W\d_]|[^\x00-\x7f]/.test(t) && !/^\d+ ?[a-z]{1,7}( ago)?$|^(just )?now$/i.test(t);
              })[0];
              if (head) out.push([head, []]);
              if (out.length && out[out.length - 1][1].indexOf(l[0]) < 0) out[out.length - 1][1].push(l[0]);
            });
            return out.length < links.length ? out : [];
          }

          return [out, ['settings ' + g.settings, 'lists ' + g.sets.length, 'pointing ' + Object.keys(g.of).length, 'local ' + g.local,
            'pins ' + pins.length, 'headings ' + heads].concat(Object.keys(g.keys).slice(0, 12)).join(', ')];
        })
    """.trimIndent()
}
