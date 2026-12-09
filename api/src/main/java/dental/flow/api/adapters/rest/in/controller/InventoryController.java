package dental.flow.api.adapters.rest.in.controller;

import dental.flow.api.adapters.rest.in.controller.dto.request.SaveEquipmentRequestDTO;
import dental.flow.api.adapters.rest.in.controller.dto.request.SaveInventoryProductRequestDTO;
import dental.flow.api.adapters.rest.in.controller.dto.request.StockMovementRequestDTO;
import dental.flow.api.adapters.rest.in.controller.dto.response.ApiResponse;
import dental.flow.api.adapters.rest.in.controller.dto.response.EquipmentResponseDTO;
import dental.flow.api.adapters.rest.in.controller.dto.response.InventoryProductResponseDTO;
import dental.flow.api.adapters.rest.in.controller.dto.response.StockMovementResponseDTO;
import dental.flow.api.application.in.InventoryUseCase;
import dental.flow.api.boot.security.ClinicAccess;
import dental.flow.api.boot.security.SecurityAuditService;
import dental.flow.api.boot.security.DentalFlowUserPrincipal;
import dental.flow.api.domain.user.Permission;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/inventory")
@Tag(name = "Inventário", description = "Produtos, movimentações de estoque e equipamentos")
public class InventoryController {
    private final InventoryUseCase service;
    private final SecurityAuditService audit;

    public InventoryController(InventoryUseCase service, SecurityAuditService audit) {
        this.service = service;
        this.audit = audit;
    }

    @PostMapping("/products")
    @Operation(summary = "Cadastrar um produto")
    public ResponseEntity<ApiResponse<InventoryProductResponseDTO>> createProduct(@RequestBody SaveInventoryProductRequestDTO request) {
        DentalFlowUserPrincipal user = ClinicAccess.currentUser();
        if (request.initialStock() != null && request.initialStock().signum() > 0) {
            ClinicAccess.requirePermission(Permission.INVENTORY_MOVEMENT);
        }
        var product = service.createProduct(user.clinicId(), user.userId(), request);
        audit.recordMutation("insumo", "CADASTRO_CRIADO", product.id(), user.userId());
        return ResponseEntity.status(201).body(ApiResponse.created("Produto cadastrado com sucesso.", product));
    }

    @GetMapping("/products")
    @Operation(summary = "Listar produtos")
    public ResponseEntity<ApiResponse<List<InventoryProductResponseDTO>>> listProducts(@RequestParam(required = false) Boolean active) {
        return ResponseEntity.ok(ApiResponse.ok("Produtos consultados com sucesso.",
                service.listProducts(ClinicAccess.currentUser().clinicId(), active)));
    }

    @GetMapping("/products/{id}")
    @Operation(summary = "Consultar um produto")
    public ResponseEntity<ApiResponse<InventoryProductResponseDTO>> getProduct(@PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.ok("Produto consultado com sucesso.",
                service.getProduct(id, ClinicAccess.currentUser().clinicId())));
    }

    @PutMapping("/products/{id}")
    @Operation(summary = "Atualizar um produto")
    public ResponseEntity<ApiResponse<InventoryProductResponseDTO>> updateProduct(@PathVariable Long id, @RequestBody SaveInventoryProductRequestDTO request) {
        DentalFlowUserPrincipal user = ClinicAccess.currentUser();
        var product = service.updateProduct(id, user.clinicId(), user.userId(), request);
        audit.recordMutation("insumo", "CADASTRO_EDITADO", id, user.userId());
        return ResponseEntity.ok(ApiResponse.ok("Produto atualizado com sucesso.", product));
    }

    @PostMapping("/products/{id}/movements")
    @Operation(summary = "Registrar uma movimentação de estoque")
    public ResponseEntity<ApiResponse<StockMovementResponseDTO>> moveStock(@PathVariable Long id, @RequestBody StockMovementRequestDTO request) {
        DentalFlowUserPrincipal user = ClinicAccess.currentUser();
        var movement = service.moveStock(id, user.clinicId(), user.userId(), request);
        audit.recordMutation("movimentacao_insumo", "ESTOQUE_MOVIMENTADO", movement.id(), user.userId());
        return ResponseEntity.status(201).body(ApiResponse.created("Estoque movimentado com sucesso.", movement));
    }

    @GetMapping("/products/{id}/movements")
    @Operation(summary = "Listar movimentações de um produto")
    public ResponseEntity<ApiResponse<List<StockMovementResponseDTO>>> listMovements(@PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.ok("Movimentações consultadas com sucesso.",
                service.listMovements(id, ClinicAccess.currentUser().clinicId())));
    }

    @PostMapping("/equipment")
    @Operation(summary = "Cadastrar um equipamento")
    public ResponseEntity<ApiResponse<EquipmentResponseDTO>> createEquipment(@RequestBody SaveEquipmentRequestDTO request) {
        DentalFlowUserPrincipal user = ClinicAccess.currentUser();
        var equipment = service.createEquipment(user.clinicId(), user.userId(), request);
        audit.recordMutation("equipamento", "CADASTRO_CRIADO", equipment.id(), user.userId());
        return ResponseEntity.status(201).body(ApiResponse.created("Equipamento cadastrado com sucesso.", equipment));
    }

    @GetMapping("/equipment")
    @Operation(summary = "Listar equipamentos")
    public ResponseEntity<ApiResponse<List<EquipmentResponseDTO>>> listEquipment(@RequestParam(required = false) Boolean active) {
        return ResponseEntity.ok(ApiResponse.ok("Equipamentos consultados com sucesso.",
                service.listEquipment(ClinicAccess.currentUser().clinicId(), active)));
    }

    @GetMapping("/equipment/{id}")
    @Operation(summary = "Consultar um equipamento")
    public ResponseEntity<ApiResponse<EquipmentResponseDTO>> getEquipment(@PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.ok("Equipamento consultado com sucesso.",
                service.getEquipment(id, ClinicAccess.currentUser().clinicId())));
    }

    @PutMapping("/equipment/{id}")
    @Operation(summary = "Atualizar um equipamento")
    public ResponseEntity<ApiResponse<EquipmentResponseDTO>> updateEquipment(@PathVariable Long id, @RequestBody SaveEquipmentRequestDTO request) {
        DentalFlowUserPrincipal user = ClinicAccess.currentUser();
        var equipment = service.updateEquipment(id, user.clinicId(), user.userId(), request);
        audit.recordMutation("equipamento", "CADASTRO_EDITADO", id, user.userId());
        return ResponseEntity.ok(ApiResponse.ok("Equipamento atualizado com sucesso.", equipment));
    }
}
