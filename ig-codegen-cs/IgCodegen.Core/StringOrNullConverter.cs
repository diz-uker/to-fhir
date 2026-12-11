using System.Text.Json;
using System.Text.Json.Serialization;

namespace IgCodegen;

/// <summary>
/// Reads a JSON string as-is and any other value (object, array, number, ...) as <c>null</c>, for
/// fields whose JSON type differs between resource types. E.g. <c>StructureDefinition.type</c> is
/// a string, but <c>NamingSystem.type</c> is a CodeableConcept object.
/// </summary>
internal sealed class StringOrNullConverter : JsonConverter<string?>
{
    public override bool HandleNull => true;

    public override string? Read(
        ref Utf8JsonReader reader,
        Type typeToConvert,
        JsonSerializerOptions options
    )
    {
        if (reader.TokenType == JsonTokenType.String)
            return reader.GetString();
        reader.Skip();
        return null;
    }

    public override void Write(Utf8JsonWriter writer, string? value, JsonSerializerOptions options)
    {
        if (value is null)
            writer.WriteNullValue();
        else
            writer.WriteStringValue(value);
    }
}
