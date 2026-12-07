package com.example.policy.write;
import org.springframework.http.*; import org.springframework.web.bind.annotation.*; import java.util.*;
@RestController @RequestMapping("/api/policies") class PolicyController {
 private final PolicyCommandService service; PolicyController(PolicyCommandService s){service=s;}
 @PostMapping ResponseEntity<?> create(@RequestBody Map<String,Object> body) throws Exception {return ResponseEntity.accepted().body(service.create(body));}
 @PostMapping("/resolved") ResponseEntity<?> createResolved(@RequestBody Map<String,Object> body) throws Exception {return ResponseEntity.accepted().body(service.createResolved(body));}
 @PostMapping("/{id}/corrections") ResponseEntity<?> correct(@PathVariable UUID id,@RequestBody Map<String,Object> body) throws Exception {return ResponseEntity.accepted().body(service.correct(id,body));}
 @GetMapping("/{id}/status") Object status(@PathVariable UUID id){return service.status(id);}
 @ExceptionHandler(IllegalStateException.class) ResponseEntity<?> conflict(IllegalStateException e){return ResponseEntity.status(409).body(Map.of("error",e.getMessage()));}
}
