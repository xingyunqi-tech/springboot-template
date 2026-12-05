package tech.xingyunqi.template.users.persistence;

import org.springframework.data.relational.core.mapping.Table;

@Table("user_roles")
public record UserRoleEntity(String role) {}
