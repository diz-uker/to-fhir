package io.github.dizuker.igcodegen;

import org.jspecify.annotations.Nullable;
import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.ValueDeserializer;

/**
 * Reads a JSON string as-is and any other value (object, array, number, ...) as {@code null}, for
 * fields whose JSON type differs between resource types. E.g. {@code StructureDefinition.type} is a
 * string, but {@code NamingSystem.type} is a CodeableConcept object.
 */
final class StringOrNullDeserializer extends ValueDeserializer<@Nullable String> {

  @Override
  public @Nullable String deserialize(JsonParser parser, DeserializationContext context) {
    if (parser.currentToken() == JsonToken.VALUE_STRING) {
      return parser.getString();
    }
    parser.skipChildren();
    return null;
  }
}
