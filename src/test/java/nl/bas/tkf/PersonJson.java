package nl.bas.tkf;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.stream.Collectors;

/**
 * Builds the JSON of a person the way a client of the API sends it, where fields that are not set are left out,
 * and the way the API returns it, where fields that are not known are null. Written out by hand here,
 * independent of the classes of the application, so the tests check the JSON of the assignment.
 */
final class PersonJson {

    private final long id;
    private String name;
    private LocalDate birthDate;
    private Long parent1;
    private Long parent2;
    private Long partner;
    private long[] children = new long[0];

    private PersonJson(long id) {
        this.id = id;
    }

    static PersonJson person(long id) {
        return new PersonJson(id);
    }

    PersonJson named(String name) {
        this.name = name;
        return this;
    }

    PersonJson bornOn(LocalDate birthDate) {
        this.birthDate = birthDate;
        return this;
    }

    PersonJson withParent(long parent) {
        this.parent1 = parent;
        return this;
    }

    PersonJson withParents(long parent1, long parent2) {
        this.parent1 = parent1;
        this.parent2 = parent2;
        return this;
    }

    PersonJson withPartner(long partner) {
        this.partner = partner;
        return this;
    }

    PersonJson withChildren(long... children) {
        this.children = children;
        return this;
    }

    /** The JSON as it is posted: only what is set. */
    @Override
    public String toString() {
        StringBuilder json = new StringBuilder("{\"id\":").append(id);
        if (name != null) {
            json.append(",\"name\":\"").append(name).append('"');
        }
        if (birthDate != null) {
            json.append(",\"birthDate\":\"").append(birthDate).append('"');
        }
        if (parent1 != null) {
            json.append(",\"parent1\":{\"id\":").append(parent1).append('}');
        }
        if (parent2 != null) {
            json.append(",\"parent2\":{\"id\":").append(parent2).append('}');
        }
        if (partner != null) {
            json.append(",\"partner\":{\"id\":").append(partner).append('}');
        }
        if (children.length > 0) {
            json.append(",\"children\":").append(references(children));
        }
        return json.append('}').toString();
    }

    /** The JSON as it is returned: every field, null when it is not known. */
    String asReturned() {
        return "{\"id\":" + id
                + ",\"name\":" + (name == null ? "null" : "\"" + name + "\"")
                + ",\"birthDate\":" + (birthDate == null ? "null" : "\"" + birthDate + "\"")
                + ",\"parent1\":" + reference(parent1)
                + ",\"parent2\":" + reference(parent2)
                + ",\"partner\":" + reference(partner)
                + ",\"children\":" + references(children) + "}";
    }

    /** The JSON array that is returned with the given people. */
    static String returned(PersonJson... people) {
        return Arrays.stream(people).map(PersonJson::asReturned).collect(Collectors.joining(",", "[", "]"));
    }

    private static String reference(Long id) {
        return id == null ? "null" : "{\"id\":" + id + "}";
    }

    private static String references(long[] ids) {
        return Arrays.stream(ids).mapToObj(id -> reference(id)).collect(Collectors.joining(",", "[", "]"));
    }
}
