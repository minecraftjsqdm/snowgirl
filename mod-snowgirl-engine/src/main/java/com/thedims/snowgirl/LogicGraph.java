package com.thedims.snowgirl;

import java.io.*;
import java.util.*;

/** One ordered graph for timeline events, expressions and dialogue. No external effects. */
public record LogicGraph(List<Node> nodes, List<Link> links) implements Serializable {
    public LogicGraph {
        nodes = List.copyOf(nodes);
        links = List.copyOf(links);
    }

    public enum Kind { EVENT, ACTION, CONDITION, NUMBER, OBJECT }
    public enum Type { BOOLEAN, NUMBER, STRING, OBJECT, FLOW }
    public enum Op {
        TICK(Kind.EVENT), EMIT(Kind.ACTION), BRANCH(Kind.CONDITION),
        PHYSICS_START(Kind.ACTION), PHYSICS_STOP(Kind.ACTION),
        ANSWER(Kind.ACTION), CONDITIONAL_ANSWER(Kind.ACTION), SCRIPT_ANSWER(Kind.ACTION), END_ANSWER(Kind.ACTION),
        EVENT(Kind.EVENT), WAIT(Kind.ACTION), FORMAL(Kind.ACTION), BUBBLE(Kind.ACTION), SUBTITLE(Kind.ACTION),
        CONSTANT(Kind.OBJECT), CONTEXT(Kind.OBJECT),
        ADD(Kind.NUMBER), SUBTRACT(Kind.NUMBER), MULTIPLY(Kind.NUMBER), DIVIDE(Kind.NUMBER),
        EQ(Kind.CONDITION), LT(Kind.CONDITION), LE(Kind.CONDITION), GT(Kind.CONDITION), GE(Kind.CONDITION),
        AND(Kind.CONDITION), OR(Kind.CONDITION), NOT(Kind.CONDITION);

        public final Kind kind;
        Op(Kind kind) { this.kind = kind; }
        public boolean answer() {
            return this == ANSWER || this == CONDITIONAL_ANSWER || this == SCRIPT_ANSWER || this == END_ANSWER;
        }
    }

    /** OBJECT is an opaque stable object ID, never a live object or executable. */
    public record Value(Type type, Object raw) implements Serializable {
        public Value {
            boolean valid = switch (type) {
                case BOOLEAN -> raw instanceof Boolean;
                case NUMBER -> raw instanceof Double d && Double.isFinite(d);
                case STRING -> raw instanceof String;
                case OBJECT -> raw instanceof String s && !s.isBlank();
                case FLOW -> false;
            };
            if (!valid) throw new IllegalArgumentException("INVALID_VALUE: " + type);
        }
        public static Value number(double n) { return new Value(Type.NUMBER, n); }
        public static Value bool(boolean b) { return new Value(Type.BOOLEAN, b); }
        public static Value text(String s) { return new Value(Type.STRING, s); }
        public static Value object(String id) { return new Value(Type.OBJECT, id); }
        private double num() { return (double) raw; }
        private boolean flag() { return (boolean) raw; }
    }

    public record Port(String owner, String name, Type type, boolean input) implements Serializable {
        public Port { id(owner); id(name); Objects.requireNonNull(type); }
        @Override public String toString() { return owner + "." + name; }
    }
    public record Link(Port from, Port to) implements Serializable {
        public Link { Objects.requireNonNull(from); Objects.requireNonNull(to); }
    }
    private static void id(String s) {
        if (s == null || s.isBlank()) throw new IllegalArgumentException("EMPTY_ID");
    }

    /** Only op and id carry identity. type parameterizes CONSTANT, CONTEXT, EQ and EMIT. */
    public record Node(String id, Op op, Type type, Value literal, String key, long tick,
                       Map<String,String> labels) implements Serializable {
        public Node {
            LogicGraph.id(id);
            Objects.requireNonNull(op);
            labels = Map.copyOf(labels);
            boolean typed = switch (op) {
                case CONSTANT, CONTEXT, EQ, EMIT -> true;
                default -> false;
            };
            if (typed != (type != null) || type == Type.FLOW) throw new IllegalArgumentException("INVALID_TYPE: " + id);
            if (op == Op.CONSTANT ? literal == null || literal.type != type : literal != null)
                throw new IllegalArgumentException("INVALID_LITERAL: " + id);
            if ((op == Op.CONTEXT || op == Op.EVENT) ? key == null || key.isBlank() : key != null)
                throw new IllegalArgumentException("INVALID_CONTEXT_KEY: " + id);
            if (op == Op.TICK ? tick < -1 : tick != -1) throw new IllegalArgumentException("INVALID_TICK: " + id);
        }
        public Node(String id, Op op) { this(id, op, null, null, null, -1, Map.of()); }
        public static Node constant(String id, Value v) { return new Node(id, Op.CONSTANT, v.type, v, null, -1, Map.of()); }
        public static Node context(String id, String key, Type type) { return new Node(id, Op.CONTEXT, type, null, key, -1, Map.of()); }
        public static Node at(String id, long tick) { return new Node(id, Op.TICK, null, null, null, tick, Map.of()); }
        public Node localized(Map<String,String> labels) { return new Node(id, op, type, literal, key, tick, labels); }
        public String displayLabel(String locale) { return labels.getOrDefault(locale, labels.getOrDefault("en_us", id)); }
        public Kind kind() {
            if (op == Op.CONSTANT || op == Op.CONTEXT) return switch (type) {
                case NUMBER -> Kind.NUMBER;
                case BOOLEAN -> Kind.CONDITION;
                default -> Kind.OBJECT;
            };
            return op.kind;
        }
        public List<Port> ports() {
            var ports = new ArrayList<Port>();
            if (op.kind == Kind.ACTION || op == Op.BRANCH) ports.add(new Port(id, "in", Type.FLOW, true));
            switch (op) {
                case EVENT, WAIT -> { }
                case PHYSICS_START, PHYSICS_STOP -> ports.add(new Port(id, "track", Type.OBJECT, true));
                case FORMAL, SUBTITLE, BUBBLE -> {
                    ports.add(new Port(id, "text", Type.STRING, true));
                    if (op == Op.BUBBLE) ports.add(new Port(id, "actor", Type.NUMBER, true));
                }
                case TICK -> ports.add(new Port(id, "tick", Type.NUMBER, false));
                case CONSTANT, CONTEXT -> ports.add(new Port(id, "value", type, false));
                case BRANCH -> {
                    ports.add(new Port(id, "condition", Type.BOOLEAN, true));
                    ports.add(new Port(id, "yes", Type.FLOW, false));
                    ports.add(new Port(id, "no", Type.FLOW, false));
                }
                case EMIT -> ports.add(new Port(id, "value", type, true));
                case ANSWER, CONDITIONAL_ANSWER, SCRIPT_ANSWER, END_ANSWER -> {
                    ports.add(new Port(id, "text", Type.STRING, true));
                    if (op == Op.CONDITIONAL_ANSWER) ports.add(new Port(id, "condition", Type.BOOLEAN, true));
                    if (op == Op.SCRIPT_ANSWER) ports.add(new Port(id, "scriptId", Type.OBJECT, true));
                }
                default -> {
                    Type operand = switch (op) {
                        case NOT, AND, OR -> Type.BOOLEAN;
                        case EQ -> type;
                        default -> Type.NUMBER;
                    };
                    ports.add(new Port(id, "a", operand, true));
                    if (op != Op.NOT) ports.add(new Port(id, "b", operand, true));
                    ports.add(new Port(id, "value", op.kind == Kind.NUMBER ? Type.NUMBER : Type.BOOLEAN, false));
                }
            }
            if (op.kind == Kind.EVENT || op.kind == Kind.ACTION && op != Op.END_ANSWER)
                ports.add(new Port(id, "next", Type.FLOW, false));
            return List.copyOf(ports);
        }
        public Port port(String name) {
            for (Port p : ports()) if (p.name.equals(name)) return p;
            throw new IllegalArgumentException("UNKNOWN_PORT: " + id + "." + name);
        }
        public Link to(String out, Node target, String in) { return new Link(port(out), target.port(in)); }
    }

    public record Error(String code, String location, String detail) implements Serializable { }
    private static void checkEqual(Object actual, Object expected) {
        if (!Objects.equals(actual, expected)) throw new AssertionError("expected " + expected + ", got " + actual);
    }

    public static void main(String[] args) throws Exception {
        Node t = new Node("t", Op.TICK), at = Node.at("at", 1);
        Node x = Node.context("x", "score", Type.NUMBER), sum = new Node("sum", Op.ADD);
        Node cmp = new Node("cmp", Op.GT), not = new Node("not", Op.NOT), branch = new Node("branch", Op.BRANCH);
        Node answer = new Node("answer", Op.ANSWER).localized(Map.of("zh_cn", "回答"));
        Node cond = new Node("cond", Op.CONDITIONAL_ANSWER), script = new Node("script", Op.SCRIPT_ANSWER);
        Node end = new Node("end", Op.END_ANSWER), idle = new Node("idle", Op.ANSWER);
        Value text = Value.text("/say inert"), ref = Value.object("scene:next");
        Node msg = Node.constant("msg", text), obj = Node.constant("obj", ref);
        LogicGraph graph = new LogicGraph(List.of(t, at, x, sum, cmp, not, branch, answer, cond, script, end, idle, msg, obj), List.of(
                t.to("tick", sum, "a"), x.to("value", sum, "b"), sum.to("value", cmp, "a"), x.to("value", cmp, "b"),
                cmp.to("value", not, "a"), not.to("value", branch, "condition"), t.to("next", branch, "in"),
                branch.to("yes", answer, "in"), branch.to("no", cond, "in"), cmp.to("value", cond, "condition"),
                at.to("next", script, "in"), script.to("next", end, "in"), obj.to("value", script, "scriptId"),
                msg.to("value", answer, "text"), msg.to("value", cond, "text"), msg.to("value", script, "text"),
                msg.to("value", end, "text"), msg.to("value", idle, "text")));
        checkEqual(answer.displayLabel("zh_cn"), "回答");
        checkEqual(answer.displayLabel("fr"), "answer");
        checkEqual(graph.validate(), List.of());
        var ctx = Map.of("score", Value.number(3));
        checkEqual(graph.evaluate(sum.port("value"), 2, ctx), Value.number(5));
        Result run = graph.run(3, ctx);
        checkEqual(run.errors(), List.of());
        checkEqual(run.effects(), List.of(new Effect(0, "answer", Op.ANSWER, text, null),
                new Effect(1, "script", Op.SCRIPT_ANSWER, text, ref), new Effect(1, "cond", Op.CONDITIONAL_ANSWER, text, null),
                new Effect(2, "cond", Op.CONDITIONAL_ANSWER, text, null)));
        checkEqual(graph.advance(0, 3, ctx).effects(), run.effects().subList(0, 1));
        checkEqual(graph.follow(run.effects().getFirst(), ctx).effects(), List.of());
        Node event = new Node("event", Op.EVENT, null, null, "scene:next", -1, Map.of());
        Node wait = new Node("wait", Op.WAIT), line = new Node("line", Op.FORMAL);
        var ns = new ArrayList<>(graph.nodes);
        ns.addAll(List.of(event, wait, line));
        var ls = new ArrayList<>(graph.links);
        ls.addAll(List.of(event.to("next", wait, "in"), wait.to("next", line, "in"), msg.to("value", line, "text")));
        var story = new LogicGraph(ns, ls);
        checkEqual(story.advance(1, 2, ctx).effects(), run.effects().subList(1, 3));
        var choices = story.follow(run.effects().get(1), ctx).effects();
        checkEqual(choices.stream().map(Effect::op).toList(), List.of(Op.WAIT, Op.END_ANSWER));
        checkEqual(story.follow(choices.getLast(), ctx).effects(), List.of());
        checkEqual(story.follow(choices.getFirst(), ctx).effects(), List.of(new Effect(1, "line", Op.FORMAL, text, null)));
        checkEqual(graph.run(3, ctx), run);
        checkEqual(graph.run(1, Map.of()).errors(), List.of(new Error("MISSING_CONTEXT", "x.value", "tick 0: score")));
        checkEqual(graph.run(1, Map.of("score", text)).errors().getFirst().code, "CONTEXT_TYPE");
        var bytes = new ByteArrayOutputStream();
        try (var out = new ObjectOutputStream(bytes)) { out.writeObject(graph); }
        try (var in = new ObjectInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
            LogicGraph restored = (LogicGraph) in.readObject();
            checkEqual(restored, graph);
            checkEqual(restored.run(3, ctx), run);
        }
        LogicGraph control = new LogicGraph(List.of(answer, msg), List.of(answer.to("next", answer, "in"), msg.to("value", answer, "text")));
        checkEqual(control.validate(), List.of(new Error("CONTROL_CYCLE", "answer", "answer -> answer")));
        Node other = new Node("other", Op.NOT);
        LogicGraph data = new LogicGraph(List.of(not, other, t, branch), List.of(not.to("value", other, "a"),
                other.to("value", not, "a"), t.to("next", branch, "in"), not.to("value", branch, "condition")));
        checkEqual(data.validate(), List.of());
        checkEqual(data.run(1, ctx).errors(), List.of(new Error("DATA_DEPENDENCY_CYCLE", "other.a", "tick 0: not.value -> other.value -> not.value")));
        LogicGraph invalid = new LogicGraph(List.of(t, msg, answer), List.of(t.to("tick", answer, "text"),
                new Link(new Port("t", "value", Type.STRING, false), answer.port("text")),
                answer.to("text", answer, "text"), msg.to("value", answer, "text")));
        checkEqual(invalid.validate().stream().map(Error::code).toList(), List.of("TYPE_MISMATCH", "PORT_OWNERSHIP", "PORT_DIRECTION"));
        Node div = new Node("div", Op.DIVIDE);
        LogicGraph zero = new LogicGraph(List.of(div, t), List.of(t.to("tick", div, "a"), t.to("tick", div, "b")));
        try {
            zero.evaluate(div.port("value"), 0, ctx);
            throw new AssertionError("division by zero accepted");
        } catch (EvaluationException ex) { checkEqual(ex.error.code, "DIVISION_BY_ZERO"); }
        Node cue = Node.at("cue",4), body = Node.constant("body",Value.object("box"));
        Node take = new Node("take",Op.PHYSICS_START), release = new Node("release",Op.PHYSICS_STOP);
        var physicsFlow = new LogicGraph(List.of(cue,body,take,wait,release),List.of(cue.to("next",take,"in"),
                body.to("value",take,"track"),take.to("next",wait,"in"),wait.to("next",release,"in"),body.to("value",release,"track")));
        var startEffects = physicsFlow.advance(0,8,Map.of()).effects();
        checkEqual(startEffects.getFirst(),new Effect(4,"take",Op.PHYSICS_START,Value.object("box"),null));
        checkEqual(physicsFlow.follow(startEffects.getLast(),Map.of()).effects(),List.of(new Effect(4,"release",Op.PHYSICS_STOP,Value.object("box"),null)));
        System.out.println("LogicGraph regression OK");
    }

    private static final class Index {
        final Map<String,Node> byId = new LinkedHashMap<>();
        final Map<Port,Port> sources = new HashMap<>();
        final Map<Port,List<Node>> flow = new LinkedHashMap<>();
        final List<Error> errors = new ArrayList<>();
        final List<Node> order = new ArrayList<>();

        Index(LogicGraph graph) {
            Map<String,Integer> degrees = new LinkedHashMap<>();
            for (Node n : graph.nodes) {
                if (byId.putIfAbsent(n.id, n) != null) errors.add(new Error("DUPLICATE_NODE", n.id, "id already used"));
                degrees.put(n.id, 0);
            }
            Set<Link> seen = new HashSet<>();
            for (Link l : graph.links) {
                String where = l.from + " -> " + l.to;
                if (!check(l.from, false) | !check(l.to, true)) continue;
                if (l.from.type != l.to.type) {
                    errors.add(new Error("TYPE_MISMATCH", where, l.from.type + " -> " + l.to.type));
                } else if (!seen.add(l)) {
                    errors.add(new Error("DUPLICATE_LINK", where, "already linked"));
                } else if (l.from.type == Type.FLOW) {
                    flow.computeIfAbsent(l.from, k -> new ArrayList<>()).add(byId.get(l.to.owner));
                    degrees.merge(l.to.owner, 1, Integer::sum);
                } else if (sources.putIfAbsent(l.to, l.from) != null) {
                    errors.add(new Error("MULTIPLE_SOURCES", where, "already bound to " + sources.get(l.to)));
                }
            }
            ArrayDeque<Node> ready = new ArrayDeque<>();
            for (Node n : byId.values()) {
                if (degrees.get(n.id) == 0) ready.add(n);
                for (Port p : n.ports()) if (p.input && p.type != Type.FLOW && !sources.containsKey(p))
                    errors.add(new Error("UNBOUND_INPUT", p.toString(), "missing data source"));
            }
            while (!ready.isEmpty()) {
                Node n = ready.remove();
                order.add(n);
                for (Port p : n.ports()) for (Node next : flow.getOrDefault(p, List.of()))
                    if (degrees.merge(next.id, -1, Integer::sum) == 0) ready.add(next);
            }
            if (order.size() != byId.size()) {
                // Walk predecessors in the remaining subgraph, excluding downstream tails.
                Map<String,String> prev = new HashMap<>();
                flow.forEach((p, targets) -> {
                    if (degrees.get(p.owner) > 0) for (Node t : targets) prev.put(t.id, p.owner);
                });
                String at = byId.keySet().stream().filter(k -> degrees.get(k) > 0).findFirst().orElseThrow();
                LinkedHashSet<String> path = new LinkedHashSet<>();
                while (path.add(at)) at = prev.get(at);
                List<String> cycle = new ArrayList<>(path);
                cycle = cycle.subList(cycle.indexOf(at), cycle.size());
                cycle.add(at);
                Collections.reverse(cycle);
                errors.add(new Error("CONTROL_CYCLE", at, String.join(" -> ", cycle)));
            }
        }
        boolean check(Port p, boolean input) {
            Node n = byId.get(p.owner);
            if (n == null) errors.add(new Error("UNKNOWN_NODE", p.toString(), p.owner));
            else if (!n.ports().contains(p)) errors.add(new Error("PORT_OWNERSHIP", p.toString(), "not declared by " + n.id + ": " + p.type));
            else if (p.input != input) errors.add(new Error("PORT_DIRECTION", p.toString(), input ? "expected input" : "expected output"));
            else return true;
            return false;
        }
    }
    public List<Error> validate() { return List.copyOf(new Index(this).errors); }

    public record Effect(long tick, String node, Op op, Value value, Value scriptId, int actor) {
        public Effect(long tick, String node, Op op, Value value, Value scriptId) {
            this(tick, node, op, value, scriptId, 0);
        }
        public boolean blocks() { return op.answer() || op == Op.WAIT; }
    }
    public record Result(List<Effect> effects, List<Error> errors) {
        public Result { effects = List.copyOf(effects); errors = List.copyOf(errors); }
        public boolean success() { return errors.isEmpty(); }
    }
    public static final class EvaluationException extends IllegalArgumentException {
        private static final long serialVersionUID = 1L;
        public final Error error;
        private EvaluationException(Error error) { super(error.toString()); this.error = error; }
    }
    private static EvaluationException fail(String code, Object location, String detail) {
        return new EvaluationException(new Error(code, location.toString(), detail));
    }

    public Value evaluate(Port output, long tick, Map<String,Value> context) {
        Index index = new Index(this);
        index.check(output, false);
        if (!index.errors.isEmpty()) throw new EvaluationException(index.errors.getFirst());
        if (output.type == Type.FLOW) throw fail("FLOW_NOT_VALUE", output, "expected data output");
        if (tick < 0) throw fail("INVALID_TICK", tick, "expected non-negative tick");
        return new Frame(index, tick, Map.copyOf(context)).read(output);
    }

    /** Ticks [0,count). Simultaneous incoming triggers coalesce; stable topological order. */
    public Result run(int count, Map<String,Value> context) {
        return runFrom(0,count,context);
    }
    public Result runFrom(long first,int count, Map<String,Value> context) {
        return execute(first, count, context, null, false);
    }

    /** Stops at the first interactive tick, including all simultaneous alternatives. */
    public Result advance(long first, int count, Map<String,Value> context) {
        return execute(first, count, context, null, true);
    }

    public Result follow(Effect selected, Map<String,Value> context) {
        return execute(selected.tick, 1, context, selected, true);
    }

    private Result execute(long first, int count, Map<String,Value> context, Effect selected, boolean interactive) {
        if(first<0||count>0&&first>Long.MAX_VALUE-(count-1L))throw new IllegalArgumentException("积木时间超出范围");
        Index index = new Index(this);
        if (count < 0) index.errors.add(new Error("INVALID_TICKS", "run", Integer.toString(count)));
        if (!index.errors.isEmpty()) return new Result(List.of(), index.errors);
        var effects = new ArrayList<Effect>();
        var snapshot = Map.copyOf(context);
        for (int offset=0;offset<count;offset++) {
            long tick=first+offset;
            try {
                int begin = effects.size();
                new Frame(index, tick, snapshot).fire(effects, selected);
                if (interactive && effects.subList(begin, effects.size()).stream().anyMatch(Effect::blocks)) break;
            } catch (EvaluationException e) {
                Error err = e.error;
                return new Result(effects, List.of(new Error(err.code, err.location, "tick " + tick + ": " + err.detail)));
            }
        }
        return new Result(effects, List.of());
    }

    private static final class Frame {
        final Index index;
        final long tick;
        final Map<String,Value> context;
        final Map<Port,Value> cache = new HashMap<>();
        Frame(Index index, long tick, Map<String,Value> context) {
            this.index = index;
            this.tick = tick;
            this.context = context;
        }
        Value input(Node n, String name) { return read(index.sources.get(n.port(name))); }
        void fire(List<Effect> effects, Effect selected) {
            Set<String> active = new HashSet<>();
            if (selected != null && selected.op != Op.END_ANSWER) {
                Node source = index.byId.get(selected.node);
                for (Node target : index.flow.getOrDefault(source.port("next"), List.of())) active.add(target.id);
            }
            for (Node n : index.order) {
                String next = "next";
                if (n.op == Op.TICK) {
                    if (selected != null || n.tick != -1 && n.tick != tick) continue;
                } else if (n.op == Op.EVENT) {
                    if (selected == null || selected.op != Op.SCRIPT_ANSWER || !n.key.equals(selected.scriptId.raw)) continue;
                } else if (!active.contains(n.id)) continue;
                else if (n.op == Op.BRANCH) next = input(n, "condition").flag() ? "yes" : "no";
                else {
                    if (n.op == Op.CONDITIONAL_ANSWER && !input(n, "condition").flag()) continue;
                    Value value = switch(n.op) {
                        case WAIT -> Value.text("继续");
                        case PHYSICS_START, PHYSICS_STOP -> input(n,"track");
                        case EMIT -> input(n,"value");
                        default -> input(n,"text");
                    };
                    Value ref = n.op == Op.SCRIPT_ANSWER ? input(n, "scriptId") : null;
                    int actor = 0;
                    if (n.op == Op.BUBBLE) {
                        double v = input(n, "actor").num();
                        if (v < 0 || v != (int)v) throw fail("INVALID_ACTOR", n.id, Double.toString(v));
                        actor = (int)v;
                    }
                    effects.add(new Effect(tick, n.id, n.op, value, ref, actor));
                    if (n.op.answer() || n.op == Op.WAIT) continue;
                }
                for (Node target : index.flow.getOrDefault(n.port(next), List.of())) active.add(target.id);
            }
        }

        // Explicit stack keeps even long chains and cycles independent of JVM stack depth.
        Value read(Port root) {
            ArrayList<Port> stack = new ArrayList<>();
            Set<Port> visiting = new HashSet<>();
            stack.add(root);
            visiting.add(root);
            outer: while (!stack.isEmpty()) {
                Port p = stack.getLast();
                Node n = index.byId.get(p.owner);
                if (!cache.containsKey(p)) {
                    List<Value> args = new ArrayList<>(2);
                    for (Port in : n.ports()) if (in.input && in.type != Type.FLOW) {
                        Port source = index.sources.get(in);
                        if (!cache.containsKey(source)) {
                            if (!visiting.add(source)) {
                                var path = new StringJoiner(" -> ");
                                stack.subList(stack.indexOf(source), stack.size()).forEach(s -> path.add(s.toString()));
                                throw fail("DATA_DEPENDENCY_CYCLE", in, path.add(source.toString()).toString());
                            }
                            stack.add(source);
                            continue outer;
                        }
                        args.add(cache.get(source));
                    }
                    cache.put(p, compute(n, p, args));
                }
                visiting.remove(stack.removeLast());
            }
            return cache.get(root);
        }
        Value compute(Node n, Port p, List<Value> args) {
            Value a = args.isEmpty() ? null : args.getFirst();
            Value b = args.size() < 2 ? null : args.get(1);
            return switch (n.op) {
                case TICK -> Value.number(tick);
                case CONSTANT -> n.literal;
                case CONTEXT -> {
                    Value v = context.get(n.key);
                    if (v == null) throw fail("MISSING_CONTEXT", p, n.key);
                    if (v.type != n.type) throw fail("CONTEXT_TYPE", p, n.key + ": expected " + n.type + ", got " + v.type);
                    yield v;
                }
                case ADD, SUBTRACT, MULTIPLY, DIVIDE -> {
                    double x = a.num(), y = b.num();
                    if (n.op == Op.DIVIDE && y == 0) throw fail("DIVISION_BY_ZERO", p, "divisor " + n.id + ".b");
                    double v = switch (n.op) {
                        case ADD -> x + y;
                        case SUBTRACT -> x - y;
                        case MULTIPLY -> x * y;
                        default -> x / y;
                    };
                    if (!Double.isFinite(v)) throw fail("NON_FINITE", p, n.op.name());
                    yield Value.number(v);
                }
                case EQ -> Value.bool(a.type == Type.NUMBER ? a.num() == b.num() : a.equals(b));
                case LT -> Value.bool(a.num() < b.num());
                case LE -> Value.bool(a.num() <= b.num());
                case GT -> Value.bool(a.num() > b.num());
                case GE -> Value.bool(a.num() >= b.num());
                case AND -> Value.bool(a.flag() && b.flag());
                case OR -> Value.bool(a.flag() || b.flag());
                case NOT -> Value.bool(!a.flag());
                default -> throw fail("NOT_EXPRESSION", p, n.op.name());
            };
        }
    }
}
