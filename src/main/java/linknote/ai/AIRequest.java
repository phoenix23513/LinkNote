package linknote.ai;
public record AIRequest(String instruction, String material) {
    public AIRequest {
        if (material == null || material.isBlank() || material.length() > 100_000)
            throw new IllegalArgumentException("材料不能为空，且最多 100000 字符");
    }
}
