package com.geeke.flow;

import com.geeke.admin.common.entity.DataPermission;
import com.geeke.admin.common.entity.Permission;
import com.geeke.admin.common.service.PermissionService;
import com.geeke.admin.entity.Role;
import com.geeke.admin.service.RoleService;
import com.geeke.org.entity.Company;
import org.junit.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

/**
 * 角色权限：医生、药师、护士、角色锁定、权限重授予、数据权限。
 */
public class RolePermissionFlowTest extends FlowTestSupport {

    @Autowired
    private RoleService roleService;

    @Autowired
    private PermissionService permissionService;

    @Test
    public void doctorRoleResolvesOutpatientResourcesAndRouters() {
        Role role = createRole("FLOW_DOC_", "流程医生角色");
        String userId = createUser("doc", role.getId());
        grant(role.getId(), "registration:create", "registration:list", "recipelInfo:list");

        List<String> permissions = permissionService.listResourcePermissionByUser(userId, COMPANY_ID);
        assertTrue(permissions.contains("registration:create"));
        assertTrue(permissions.contains("recipelInfo:list"));
        assertFalse("医生角色不应被授予发药权限", permissions.contains("dispensing:list"));
        assertFalse(permissionService.listRouterPermission(userId, COMPANY_ID).isEmpty());
    }

    @Test
    public void pharmacistRoleResolvesDispensingAndStockWithoutPrescribing() {
        Role role = createRole("FLOW_PHA_", "流程药师角色");
        String userId = createUser("pha", role.getId());
        grant(role.getId(), "dispensing:list", "dispensing:read", "drug:list", "stuff:list");

        List<String> permissions = permissionService.listResourcePermissionByUser(userId, COMPANY_ID);
        assertTrue(permissions.contains("dispensing:list"));
        assertTrue(permissions.contains("drug:list"));
        assertFalse("药师角色不应能开方", permissions.contains("registration:create"));
    }

    @Test
    public void nurseRoleResolvesRegistrationWithoutDispensing() {
        Role role = createRole("FLOW_NUR_", "流程护士角色");
        String userId = createUser("nur", role.getId());
        grant(role.getId(), "registration:read", "registration:list");

        List<String> permissions = permissionService.listResourcePermissionByUser(userId, COMPANY_ID);
        assertTrue(permissions.contains("registration:read"));
        assertFalse("护士角色不应有发药权限", permissions.contains("dispensing:list"));
    }

    @Test
    public void lockedRolePermissionsAreIgnored() {
        Role role = createRole("FLOW_LCK_", "流程锁定角色");
        String userId = createUser("lck", role.getId());
        grant(role.getId(), "registration:read");

        jdbcTemplate.update("update sys_role set is_locked = '1' where id = ?", role.getId());
        assertTrue(permissionService.listResourcePermissionByUser(userId, COMPANY_ID).isEmpty());
    }

    @Test
    public void regrantingRoleReplacesPreviousPermissionSet() {
        Role role = createRole("FLOW_RGT_", "流程重授角色");
        String userId = createUser("rgt", role.getId());
        grant(role.getId(), "registration:read");
        assertTrue(permissionService.listResourcePermissionByUser(userId, COMPANY_ID)
                .contains("registration:read"));

        grant(role.getId(), "dispensing:list");
        List<String> permissions = permissionService.listResourcePermissionByUser(userId, COMPANY_ID);
        assertTrue(permissions.contains("dispensing:list"));
        assertFalse("重授后旧权限应被删除", permissions.contains("registration:read"));
    }

    @Test
    public void dataPermissionIsScopedToRoleAndUser() {
        Role role = createRole("FLOW_DAT_", "流程数据权限角色");
        String userId = createUser("dat", role.getId());

        List<Map<String, Object>> resources = jdbcTemplate.queryForList(
                "select id, router_id from sys_resource where permission = ?", "registration:read");
        assertFalse(resources.isEmpty());
        String routerId = String.valueOf(resources.get(0).get("router_id"));

        Permission permission = new Permission();
        permission.setResourceIds(new String[]{String.valueOf(resources.get(0).get("id"))});
        permission.setRouterIds(new String[]{routerId});
        DataPermission dataPermission = new DataPermission();
        dataPermission.setRouterId(routerId);
        dataPermission.setRoleId(role.getId());
        dataPermission.setMetaId(routerId);
        dataPermission.setConditions("{\"company_id\":\"" + COMPANY_ID + "\"}");
        permission.setDataPermissions(Collections.singletonList(dataPermission));
        permissionService.savePermission(role.getId(), permission);

        List<DataPermission> dataPermissions =
                permissionService.listDataPermissionByUserId(userId, COMPANY_ID);
        assertNotNull(dataPermissions);
        assertFalse(dataPermissions.isEmpty());
        assertTrue(dataPermissions.get(0).getConditions().contains(COMPANY_ID));
    }

    private Role createRole(String prefix, String name) {
        Role role = new Role();
        role.setCompany(companyService.get(COMPANY_ID));
        role.setCode(prefix + System.nanoTime());
        role.setName(name);
        role.setIsLocked(0);
        return roleService.save(role);
    }

    private String createUser(String prefix, String roleId) {
        String id = String.valueOf(Math.abs(System.nanoTime()));
        String loginName = prefix + (Math.abs(System.nanoTime()) % 100000000L);
        jdbcTemplate.update(
                "insert into sys_user (id, company_id, name, login_name, login_password, is_locked, phone, email, " +
                        "create_by, create_date, update_by, update_date, del_flag, is_admin, is_wxuser) " +
                        "values (?, ?, ?, ?, ?, '0', ?, ?, 'flow', now(), 'flow', now(), '0', '0', '0')",
                id, COMPANY_ID, "流程用户-" + prefix, loginName, "x",
                "139" + (Math.abs(System.nanoTime()) % 100000000L),
                prefix + "@example.com");
        jdbcTemplate.update(
                "insert into sys_user_role (id, user_id, role_id, company_id, create_by, create_date, " +
                        "update_by, update_date, del_flag) values (?, ?, ?, ?, 'flow', now(), 'flow', now(), '0')",
                String.valueOf(Math.abs(System.nanoTime())), id, roleId, COMPANY_ID);
        return id;
    }

    private void grant(String roleId, String... permissionCodes) {
        String placeholders = String.join(",", Collections.nCopies(permissionCodes.length, "?"));
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "select id, router_id from sys_resource where permission in (" + placeholders + ")",
                (Object[]) permissionCodes);
        Set<String> resourceIds = new LinkedHashSet<>();
        Set<String> routerIds = new LinkedHashSet<>();
        for (Map<String, Object> row : rows) {
            resourceIds.add(String.valueOf(row.get("id")));
            routerIds.add(String.valueOf(row.get("router_id")));
        }
        Permission permission = new Permission();
        permission.setResourceIds(resourceIds.toArray(new String[0]));
        permission.setRouterIds(routerIds.toArray(new String[0]));
        permissionService.savePermission(roleId, permission);
    }
}
