package pl.edu.pwr.io;

public record RoutingRuleDto(
        String category,
        String department,
        String channel
) {
    public static RoutingRuleDto from(RoutingRule r) {
        return new RoutingRuleDto(r.getCategory(), r.getDepartmentName(), r.getChannel());
    }
}
