# Pop-up sender

`worker.js` is one file without dependencies, for Cloudflare Workers (the free plan is enough).

1. **Upload it** as an ES module worker, with a Durable Object binding named `STATION` for its class `Station` (`new_sqlite_classes`), and with logs off. `wrangler deploy` in this folder does just that.
2. **Make a key at Google** for your Firebase project: a service account whose only role is *Firebase Cloud Messaging API Admin*, and a JSON key for it.
3. **Connect the phone**: in Eddi Station, *Pop-ups from Claude*, type the address of the worker and pick the key file. The first phone that connects owns the sender.
4. **Connect Claude**: add `https://<address>/mcp` as a custom connector, press *Copy sign-in code* in Eddi Station and paste it on the page that opens.

It takes at most 10 pop-ups a minute and 150 a day. What it stores is sealed with keys that only the phone and Claude hold. If the phone is lost, set the plain variable `GENERATION` to a new value and start again at 3.

## From any Claude session

Claude Code that is signed in with the same Claude account has the connector by itself, and so do chats. Ask for a pop-up in plain words, or let a hook send one: [`hooks-example.json`](hooks-example.json) goes into `~/.claude/settings.json`. It uses the connector, so no key lies on the computer. It names the pop-up after the folder and comes when Claude needs an okay, and when it has finished and waits. For one after every single answer, use the `Stop` event with `"text": "${last_assistant_message}"` instead of the second part. `server` is the connector's name as `/mcp` shows it.

## The to-do list

The connector has two more tools, `see_todo_list` and `change_todo_list`, for the to-do list in Eddi Station. Claude is told to add only what you asked for. The list is sealed like the rest, holds up to 200 items, and drops the ticked ones after 30 days.

To update an older sender, upload the new `worker.js` over it. The phone and Claude stay connected, and only Claude sessions started after that see the new tools.

## Tests

`node --test worker.test.mjs`
