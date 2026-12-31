package com.ruoyi.common.utils;

/**
 * 口令复杂度校验工具：8-20 位，且至少包含大写字母、小写字母、数字、特殊字符中的三类。
 */
public class PasswordPolicy
{
    /** 口令最小长度 */
    public static final int MIN_LENGTH = 8;

    /** 口令最大长度 */
    public static final int MAX_LENGTH = 20;

    /** 校验口令复杂度，返回 null 表示通过，否则返回原因 */
    public static String validate(String password)
    {
        if (StringUtils.isEmpty(password))
        {
            return "密码不能为空";
        }
        if (password.length() < MIN_LENGTH || password.length() > MAX_LENGTH)
        {
            return "密码长度必须为 " + MIN_LENGTH + " 到 " + MAX_LENGTH + " 位";
        }
        if (password.chars().anyMatch(Character::isWhitespace))
        {
            return "密码不能包含空白字符";
        }
        int types = 0;
        if (password.matches(".*[A-Z].*"))
        {
            types++;
        }
        if (password.matches(".*[a-z].*"))
        {
            types++;
        }
        if (password.matches(".*\\d.*"))
        {
            types++;
        }
        if (password.matches(".*[^A-Za-z0-9].*"))
        {
            types++;
        }
        if (types < 3)
        {
            return "密码须至少包含大写字母、小写字母、数字、特殊字符中的三类";
        }
        return null;
    }
}
