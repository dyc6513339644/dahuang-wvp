package com.ruoyi.common.utils;

import java.sql.Connection;
import java.sql.DatabaseMetaData;
import javax.sql.DataSource;
import org.springframework.stereotype.Component;

/**
 * 数据库方言持有者，支持 MySQL、PostgreSQL、达梦、SQLite 与人大金仓的方言 SQL 片段切换。
 *
 * @author ruoyi
 */
@Component
public final class DatabaseDialectHolder {

    private static volatile boolean dm = false;
    private static volatile boolean sqlite = false;
    private static volatile boolean postgresql = false;
    private static volatile boolean kingbase = false;

    DatabaseDialectHolder(DataSource dataSource) {
        try (Connection conn = dataSource.getConnection()) {
            DatabaseMetaData meta = conn.getMetaData();
            String productName = meta.getDatabaseProductName().toLowerCase();
            if (productName.contains("kingbase")) {
                // 人大金仓 KingbaseES 按 PostgreSQL 兼容模式处理
                kingbase = true;
            } else if (productName.contains("dm")) {
                dm = true;
            } else if (productName.contains("sqlite")) {
                sqlite = true;
            } else if (productName.contains("postgresql")) {
                postgresql = true;
            }
            // 其余数据库默认按 MySQL 处理
        } catch (Exception e) {
            // 元数据获取失败时默认按 MySQL 处理
        }
    }

    /** 判断当前数据库是否为达梦。 */
    public static boolean isDM() {
        return dm;
    }

    /** 判断当前数据库是否为 SQLite。 */
    public static boolean isSQLite() {
        return sqlite;
    }

    /** 判断当前数据库是否为 PostgreSQL。 */
    public static boolean isPostgreSQL() {
        return postgresql;
    }

    /** 判断当前数据库是否为人大金仓 KingbaseES。 */
    public static boolean isKingbase() {
        return kingbase;
    }

    /** 判断当前数据库是否属于 PostgreSQL 语法体系（PostgreSQL 与人大金仓 PG 兼容模式）。 */
    public static boolean isPgLike() {
        return postgresql || kingbase;
    }

    /** 判断当前数据库是否为 MySQL。 */
    public static boolean isMySQL() {
        return !dm && !sqlite && !postgresql && !kingbase;
    }

    // 数据库类型标识

    /** 获取当前数据库类型标识，与 MyBatis-Plus DbType 及 Mapper 的 dbType 参数保持一致。 */
    public static String getDbType() {
        if (kingbase) return "kingbasees";
        if (dm) return "dm";
        if (sqlite) return "sqlite";
        if (postgresql) return "postgresql";
        return "mysql";
    }

    // 方言 SQL 片段

    /** 返回限制单行的方言 SQL 片段。 */
    public static String limitOne() {
        return dm ? " FETCH FIRST 1 ROWS ONLY" : " LIMIT 1";
    }

    /** 生成等价于 FIND_IN_SET 的方言条件表达式。 */
    public static String findInSet(String col, String param) {
        if (dm || sqlite) {
            return "INSTR(',' || " + col + " || ',', ',' || " + param + " || ',') > 0";
        }
        if (postgresql || kingbase) {
            return "CAST(" + param + " AS varchar) = ANY(string_to_array(" + col + ", ','))";
        }
        return "FIND_IN_SET(" + param + ", " + col + ")";
    }

    /** 将时间列或表达式格式化为 yyyyMMdd 字符串。 */
    public static String dateYmd(String expr) {
        if (dm || postgresql || kingbase) {
            return "to_char(" + expr + ", 'YYYYMMDD')";
        }
        if (sqlite) {
            return "strftime('%Y%m%d', " + expr + ")";
        }
        return "date_format(" + expr + ", '%Y%m%d')";
    }

    /** 将 yyyy-MM-dd 字符串参数转换为 yyyyMMdd 字符串。 */
    public static String dateParamYmd(String param) {
        if (dm || postgresql || kingbase || sqlite) {
            return "replace(" + param + ", '-', '')";
        }
        return "date_format(" + param + ", '%Y%m%d')";
    }
}
