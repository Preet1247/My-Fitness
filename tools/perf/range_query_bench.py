import sqlite3,time,random,statistics
def build(idx):
    db=sqlite3.connect(':memory:')
    db.execute("CREATE TABLE heart_rate_sample (id INTEGER PRIMARY KEY AUTOINCREMENT, deviceId TEXT NOT NULL, timestampMs INTEGER NOT NULL, bpm INTEGER NOT NULL, isDemo INTEGER NOT NULL DEFAULT 0)")
    db.execute("CREATE UNIQUE INDEX u ON heart_rate_sample(deviceId,timestampMs)")
    if idx: db.execute("CREATE INDEX t ON heart_rate_sample(timestampMs)")
    t0=1_700_000_000_000; n=2*365*1440
    random.seed(1)
    db.executemany("INSERT INTO heart_rate_sample(deviceId,timestampMs,bpm) VALUES ('d1',?,?)",((t0+i*60000,60+random.randint(0,60)) for i in range(n)))
    db.commit(); return db,t0,n
def t(db,sql,args,reps=30):
    ts=[]
    for _ in range(reps):
        s=time.perf_counter(); db.execute(sql,args).fetchall(); ts.append((time.perf_counter()-s)*1000)
    return statistics.median(ts)
day=86400000
for idx in (False,True):
    db,t0,n=build(idx); end=t0+n*60000
    r1=t(db,"SELECT * FROM heart_rate_sample WHERE timestampMs >= ? AND timestampMs < ? ORDER BY timestampMs",(end-day,end))
    r7=t(db,"SELECT ((timestampMs + 0) / 3600000) AS b, AVG(bpm), MIN(bpm), MAX(bpm), COUNT(*) FROM heart_rate_sample WHERE timestampMs >= ? AND timestampMs < ? GROUP BY b ORDER BY b",(end-7*day,end))
    r90=t(db,"SELECT ((timestampMs + 0) / 86400000) AS b, AVG(bpm), MIN(bpm), MAX(bpm), COUNT(*) FROM heart_rate_sample WHERE timestampMs >= ? AND timestampMs < ? GROUP BY b ORDER BY b",(end-90*day,end),10)
    print(f"index={idx} rows={n} day_raw={r1:.2f}ms week_hourly={r7:.2f}ms 90d_daily={r90:.2f}ms sqlite={sqlite3.sqlite_version}")
