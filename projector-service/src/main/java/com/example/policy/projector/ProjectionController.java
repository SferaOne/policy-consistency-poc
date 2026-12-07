package com.example.policy.projector;
import org.springframework.jdbc.core.JdbcTemplate; import org.springframework.web.bind.annotation.*; import java.util.*;
@RestController @RequestMapping("/api/projections") class ProjectionController { private final JdbcTemplate db; ProjectionController(JdbcTemplate d){db=d;} @GetMapping("/{id}") Object get(@PathVariable UUID id){return db.queryForMap("select policy_id,version,document,updated_at from policy_projection where policy_id=?",id);} }
