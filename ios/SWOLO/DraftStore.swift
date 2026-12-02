import Foundation
import SQLite3

struct PostDraft: Identifiable {
    let id: String
    let content: String
    let state: String
    let attempts: Int
    let error: String
    let serverID: String
}

/// Local-only, account-and-server scoped text drafts. No background sync is implied.
final class DraftStore {
    private var db: OpaquePointer?
    private let transient = unsafeBitCast(-1, to: sqlite3_destructor_type.self)
    init() throws {
        let directory = try FileManager.default.url(for: .applicationSupportDirectory, in: .userDomainMask, appropriateFor: nil, create: true).appendingPathComponent("Drafts", isDirectory: true)
        try FileManager.default.createDirectory(at: directory, withIntermediateDirectories: true, attributes: [.protectionKey: FileProtectionType.completeUntilFirstUserAuthentication])
        var protectedDirectory = directory
        var values = URLResourceValues(); values.isExcludedFromBackup = true
        try protectedDirectory.setResourceValues(values)
        let path = directory.appendingPathComponent("drafts.sqlite").path
        guard sqlite3_open(path, &db) == SQLITE_OK else { sqlite3_close(db); db = nil; throw ApiError.message("Could not open the local draft database") }
        do {
            try execute("PRAGMA secure_delete=ON")
            try execute("CREATE TABLE IF NOT EXISTS drafts (id TEXT PRIMARY KEY, scope TEXT NOT NULL, content TEXT NOT NULL, state TEXT NOT NULL, attempts INTEGER NOT NULL DEFAULT 0, last_error TEXT NOT NULL DEFAULT '', server_id TEXT NOT NULL DEFAULT '', created REAL NOT NULL)")
        } catch { sqlite3_close(db); db = nil; throw error }
    }
    deinit { sqlite3_close(db) }
    private func execute(_ sql: String) throws {
        guard sqlite3_exec(db, sql, nil, nil, nil) == SQLITE_OK else { throw ApiError.message("Local draft storage failed") }
    }
    private func statement(_ sql: String, _ values: [String]) throws -> OpaquePointer {
        var stmt: OpaquePointer?
        guard sqlite3_prepare_v2(db, sql, -1, &stmt, nil) == SQLITE_OK, let stmt = stmt else { throw ApiError.message("Local draft storage failed") }
        for (i, value) in values.enumerated() {
            guard sqlite3_bind_text(stmt, Int32(i + 1), value, -1, transient) == SQLITE_OK else { sqlite3_finalize(stmt); throw ApiError.message("Local draft storage failed") }
        }
        return stmt
    }
    private func update(_ sql: String, _ values: [String]) throws -> Int32 {
        let stmt = try statement(sql, values); defer { sqlite3_finalize(stmt) }
        guard sqlite3_step(stmt) == SQLITE_DONE else { throw ApiError.message("Could not save local draft; check device storage") }
        return sqlite3_changes(db)
    }
    func create(scope: String, content: String) throws {
        _ = try update("INSERT INTO drafts (id,scope,content,state,created) VALUES (?,?,?,'draft',?)", [UUID().uuidString.lowercased(), scope, content, String(Date().timeIntervalSince1970)])
    }
    func edit(scope: String, id: String, content: String) throws {
        guard try update("UPDATE drafts SET content=? WHERE id=? AND scope=? AND state='draft'", [content,id,scope]) == 1 else { throw ApiError.message("Only unsent drafts can be edited") }
    }
    func sending(scope: String, id: String) throws {
        guard try update("UPDATE drafts SET state='sending', attempts=attempts+1, last_error='' WHERE id=? AND scope=? AND state IN ('draft','failed','sending')", [id,scope]) == 1 else { throw ApiError.message("Draft cannot be submitted") }
    }
    func failed(scope: String, id: String, error: String, conflict: Bool) throws {
        guard try update("UPDATE drafts SET state=?, last_error=? WHERE id=? AND scope=? AND state='sending'", [conflict ? "conflict" : "failed",String(error.prefix(500)),id,scope]) == 1 else { throw ApiError.message("Could not update draft status") }
    }
    func confirmed(scope: String, id: String, serverID: String) throws {
        guard try update("UPDATE drafts SET state='confirmed', server_id=?, last_error='' WHERE id=? AND scope=? AND state='sending'", [serverID,id,scope]) == 1 else { throw ApiError.message("Could not save server acknowledgement; retry safely") }
    }
    func remove(scope: String, id: String) throws { _ = try update("DELETE FROM drafts WHERE id=? AND scope=?", [id,scope]) }
    func clear(scope: String) throws { _ = try update("DELETE FROM drafts WHERE scope=?", [scope]) }
    func list(scope: String) throws -> [PostDraft] {
        let stmt = try statement("SELECT id,content,state,attempts,last_error,server_id FROM drafts WHERE scope=? ORDER BY created,id", [scope]); defer { sqlite3_finalize(stmt) }
        func string(_ col: Int32) -> String { guard let value = sqlite3_column_text(stmt,col) else { return "" }; return String(cString:value) }
        var result: [PostDraft] = []
        while true {
            let step = sqlite3_step(stmt)
            if step == SQLITE_DONE { break }
            guard step == SQLITE_ROW else { throw ApiError.message("Could not read local drafts") }
            result.append(PostDraft(id:string(0),content:string(1),state:string(2),attempts:Int(sqlite3_column_int(stmt,3)),error:string(4),serverID:string(5)))
        }
        return result
    }
}
