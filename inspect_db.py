import sqlite3, json
con = sqlite3.connect(r"C:\Users\anike\.local\share/opencode/opencode.db")
cur = con.cursor()
cur.execute("SELECT id, title FROM session_v2")
for r in cur.fetchall():
    print(r)
