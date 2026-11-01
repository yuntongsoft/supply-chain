package com.supplychain.module.system.service.impl;

import cn.dev33.satoken.stp.SaTokenInfo;
import cn.dev33.satoken.stp.StpUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.common.enums.StatusEnum;
import com.supplychain.common.config.BusinessConfig;
import com.supplychain.common.util.PasswordUtil;
import com.supplychain.module.system.dto.AdminLoginDTO;
import com.supplychain.module.system.dto.AdminUserDTO;
import com.supplychain.module.system.entity.SysUser;
import com.supplychain.module.system.mapper.SysUserMapper;
import com.supplychain.module.system.entity.SysRole;
import com.supplychain.module.system.service.SysRoleService;
import com.supplychain.module.system.service.SysUserService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 系统用户 Service 实现
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SysUserServiceImpl implements SysUserService {

    private final SysUserMapper sysUserMapper;
    private final BusinessConfig businessConfig;
    private final SysRoleService sysRoleService;

    @Override
    public PageResult<AdminUserDTO> page(PageParam param, String keyword, String phone, Long roleId, Integer status) {
        log.info("[系统用户分页查询] 开始查询，参数: pageNum={}, pageSize={}, keyword={}, phone={}, roleId={}, status={}", 
                param.getPageNum(), param.getPageSize(), keyword, phone, roleId, status);
        
        Page<SysUser> page = new Page<>(param.getPageNum(), param.getPageSize());
        LambdaQueryWrapper<SysUser> wrapper = buildUserWrapper(keyword, phone, roleId, status);
        Page<SysUser> result = sysUserMapper.selectPage(page, wrapper);
        
        // 转换为DTO
        PageResult<AdminUserDTO> dtoResult = PageResult.of(
                result.getRecords().stream()
                        .map(this::convertToUserDTO)
                        .toList(),
                result.getTotal(),
                param.getPageNum(),
                param.getPageSize()
        );
        
        log.info("[系统用户分页查询] 查询完成，总数: {}, 当前页记录数: {}", result.getTotal(), dtoResult.getRecords().size());
        return dtoResult;
    }

    @Override
    public AdminUserDTO getById(Long id) {
        log.info("[系统用户详情查询] 开始查询，ID: {}", id);
        
        SysUser user = sysUserMapper.selectById(id);
        if (user == null) {
            throw new BusinessException("USER_NOT_FOUND", "用户不存在");
        }
        
        AdminUserDTO dto = convertToUserDTO(user);
        log.info("[系统用户详情查询] 查询完成，用户名: {}", user.getUsername());
        return dto;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void save(SysUser user) {
        log.info("[系统用户新增] 开始新增，用户名: {}", user.getUsername());
        
        // 检查用户名是否已存在
        checkUsernameExists(user.getUsername(), null);
        
        // 密码加密
        user.setPassword(encryptPassword(user.getPassword()));
        sysUserMapper.insert(user);
        
        log.info("[系统用户新增] 新增成功，用户ID: {}", user.getId());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void update(SysUser user) {
        log.info("[系统用户更新] 开始更新，用户ID: {}", user.getId());
        
        // 检查用户是否存在
        SysUser existingUser = sysUserMapper.selectById(user.getId());
        if (existingUser == null) {
            throw new BusinessException("USER_NOT_FOUND", "用户不存在");
        }
        
        // 如果修改了用户名，检查是否重复
        if (user.getUsername() != null && !user.getUsername().equals(existingUser.getUsername())) {
            checkUsernameExists(user.getUsername(), user.getId());
        }
        
        // 更新时不修改密码
        user.setPassword(null);
        sysUserMapper.updateById(user);
        
        log.info("[系统用户更新] 更新成功，用户ID: {}", user.getId());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void updateStatus(Long id, String status) {
        log.info("[系统用户状态更新] 开始更新，用户ID: {}, 新状态: {}", id, status);
        
        SysUser existingUser = sysUserMapper.selectById(id);
        if (existingUser == null) {
            throw new BusinessException("USER_NOT_FOUND", "用户不存在");
        }
        
        SysUser user = new SysUser();
        user.setId(id);
        user.setStatus(status);
        sysUserMapper.updateById(user);
        
        log.info("[系统用户状态更新] 更新成功，用户ID: {}", id);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void resetPassword(Long id) {
        log.info("[系统用户密码重置] 开始重置，用户ID: {}", id);
        
        // 检查用户是否存在
        SysUser existingUser = sysUserMapper.selectById(id);
        if (existingUser == null) {
            throw new BusinessException("USER_NOT_FOUND", "用户不存在");
        }
        
        // 从配置文件读取默认密码
        String defaultPassword = businessConfig.getUser().getDefaultPassword();
        log.debug("[系统用户密码重置] 使用默认密码: {}", defaultPassword);
        
        SysUser user = new SysUser();
        user.setId(id);
        user.setPassword(encryptPassword(defaultPassword));
        sysUserMapper.updateById(user);
        
        log.info("[系统用户密码重置] 重置成功，用户ID: {}", id);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id) {
        log.info("[系统用户删除] 开始删除，用户ID: {}", id);
        
        // 检查用户是否存在
        SysUser existingUser = sysUserMapper.selectById(id);
        if (existingUser == null) {
            throw new BusinessException("USER_NOT_FOUND", "用户不存在");
        }
        
        // 使用MyBatis-Plus的逻辑删除功能
        boolean success = sysUserMapper.deleteById(id) > 0;
        if (!success) {
            throw new BusinessException("DELETE_FAILED", "删除失败");
        }
        
        log.info("[系统用户删除] 删除成功，用户ID: {}", id);
    }

    @Override
    public AdminLoginDTO login(String username, String password) {
        log.info("[系统用户登录] 开始登录，用户名: {}", username);
        
        // 查询用户
        SysUser user = findUserByUsername(username);
        
        // 校验账号状态
        validateUserStatus(user);
        
        // 校验密码
        validatePassword(user, password);

        // 存量 MD5 密码自动升级为 BCrypt（仅当本次输入为明文时）
        if (PasswordUtil.shouldUpgrade(password, user.getPassword())) {
            SysUser upgrade = new SysUser();
            upgrade.setId(user.getId());
            upgrade.setPassword(PasswordUtil.encode(password));
            sysUserMapper.updateById(upgrade);
            log.info("[系统用户登录] 旧版密码哈希已升级为BCrypt，用户ID: {}", user.getId());
        }
        
        // 登录并获取 Token
        StpUtil.login(user.getId());
        StpUtil.getSession().set("user", user);
        StpUtil.getSession().set("source", "admin");
        SaTokenInfo tokenInfo = StpUtil.getTokenInfo();
        
        // 转换为 DTO
        AdminUserDTO userDTO = convertToUserDTO(user);
        
        AdminLoginDTO loginDTO = AdminLoginDTO.builder()
                .token(tokenInfo.getTokenValue())
                .user(userDTO)
                .build();
        
        log.info("[系统用户登录] 登录成功，用户ID: {}, 用户名: {}", user.getId(), username);
        return loginDTO;
    }

    @Override
    public AdminUserDTO getCurrentUserInfo() {
        log.info("[获取当前用户信息] 开始获取");
        
        Long userId = StpUtil.getLoginIdAsLong();
        SysUser user = sysUserMapper.selectById(userId);
        if (user == null) {
            throw new BusinessException("USER_NOT_LOGIN", "用户未登录");
        }
        
        AdminUserDTO dto = convertToUserDTO(user);
        log.info("[获取当前用户信息] 获取成功，用户ID: {}", user.getId());
        return dto;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void changePassword(Long userId, String oldPassword, String newPassword) {
        log.info("[修改密码] 开始修改，用户ID: {}", userId);
        
        // 查询用户
        SysUser user = sysUserMapper.selectById(userId);
        if (user == null) {
            throw new BusinessException("USER_NOT_FOUND", "用户不存在");
        }
        
        // 兼容旧版 MD5 存量数据
        if (!PasswordUtil.matches(oldPassword, user.getPassword())) {
            throw new BusinessException("PASSWORD_ERROR", "原密码错误");
        }

        SysUser updateUser = new SysUser();
        updateUser.setId(userId);
        updateUser.setPassword(PasswordUtil.encode(newPassword));
        sysUserMapper.updateById(updateUser);
        
        log.info("[修改密码] 修改成功，用户ID: {}", userId);
    }

    /**
     * 将 SysUser 转换为 AdminUserDTO
     */
    private AdminUserDTO convertToUserDTO(SysUser user) {
        // 获取角色编码（用于前端映射）和角色名称
        String roleCode = "";
        String roleName = "";
        if (user.getRoleId() != null) {
            try {
                SysRole role = sysRoleService.getById(user.getRoleId());
                if (role != null) {
                    roleCode = role.getRoleCode();   // 角色编码（用于前端映射）
                    roleName = role.getRoleName();   // 角色名称
                }
            } catch (Exception e) {
                log.warn("[用户信息转换] 获取角色信息失败，角色ID: {}", user.getRoleId());
            }
        }
        
        return AdminUserDTO.builder()
                .id(user.getId())
                .username(user.getUsername())
                .realName(user.getRealName())
                .phone(user.getPhone())
                .email(user.getEmail())
                .roleId(user.getRoleId())
                .role(roleCode)  // 返回角色编码，供前端映射显示名称
                .status(user.getStatus())
                .createTime(user.getCreateTime())
                .build();
    }

    /**
     * 构建用户查询条件
     */
    private LambdaQueryWrapper<SysUser> buildUserWrapper(String keyword, String phone, Long roleId, Integer status) {
        return new LambdaQueryWrapper<SysUser>()
                .and(keyword != null && !keyword.isEmpty(), w -> w
                        .like(SysUser::getUsername, keyword)
                        .or()
                        .like(SysUser::getRealName, keyword))
                .eq(phone != null && !phone.isEmpty(), SysUser::getPhone, phone)
                .eq(roleId != null, SysUser::getRoleId, roleId)
                .eq(status != null, SysUser::getStatus, status)
                .orderByDesc(SysUser::getCreateTime);
    }

    /**
     * 密码加密
     */
    private String encryptPassword(String password) {
        return PasswordUtil.encode(password);
    }

    /**
     * 根据用户名查找用户
     */
    private SysUser findUserByUsername(String username) {
        LambdaQueryWrapper<SysUser> wrapper = new LambdaQueryWrapper<SysUser>()
                .eq(SysUser::getUsername, username);
        SysUser user = sysUserMapper.selectOne(wrapper);
        if (user == null) {
            throw new BusinessException("LOGIN_FAILED", "用户名或密码错误");
        }
        return user;
    }

    /**
     * 校验用户状态
     */
    private void validateUserStatus(SysUser user) {
        if (user.getStatus() != null && StatusEnum.CommontStatus.DISABLED.getValue().equals(user.getStatus())) {
            throw new BusinessException("USER_DISABLED", "账号已被禁用，请联系管理员");
        }
    }

    /**
     * 校验密码
     * 前端已对密码进行MD5加密，后端直接比对即可
     */
    private void validatePassword(SysUser user, String password) {
        if (!PasswordUtil.matches(password, user.getPassword())) {
            throw new BusinessException("LOGIN_FAILED", "用户名或密码错误");
        }
    }

    /**
     * 检查用户名是否已存在
     */
    private void checkUsernameExists(String username, Long excludeId) {
        LambdaQueryWrapper<SysUser> wrapper = new LambdaQueryWrapper<SysUser>()
                .eq(SysUser::getUsername, username);
        
        if (excludeId != null) {
            wrapper.ne(SysUser::getId, excludeId);
        }
        
        Long count = sysUserMapper.selectCount(wrapper);
        if (count > 0) {
            throw new BusinessException("USERNAME_EXISTS", "用户名已存在");
        }
    }
}
