# hex direct

a small android app that opens hexagon from a country where it's blocked, for when the site doesn't take applications over a vpn.

- the page and the forms go **around** the vpn, over the phone's normal wifi or mobile network. every request gets its own small connection, and if needed the site's name is sent in two parts
- pictures and scripts go the usual way, so through the vpn when it's on. no cookies go with them
- only talks to `hxagon.xyz` or `hexagon.pw`. a form is never sent twice by itself

it does not hide a vpn from anything, it just doesn't use it for the form. a vpn with "block connections without vpn" on stops it.

`build.sh` builds it, `test/run.sh` tests the connection against three fake blocks, `test/page.js` tests the page. not made by or connected to hexagon.
